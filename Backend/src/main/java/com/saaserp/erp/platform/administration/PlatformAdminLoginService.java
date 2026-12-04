package com.saaserp.erp.platform.administration;

import com.saaserp.erp.platform.audit.application.CorrelationIdContext;
import com.saaserp.erp.platform.identity.application.FactorCryptography;
import com.saaserp.erp.platform.identity.application.PasswordVerification;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.webauthn.api.*;
import org.springframework.security.web.webauthn.management.*;
import org.springframework.security.web.webauthn.jackson.WebauthnJacksonModule;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.TransactionDefinition;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlatformAdminLoginService {
    private final JdbcTemplate jdbc;
    private final PasswordVerification passwords;
    private final FactorCryptography crypto;
    private final TransactionTemplate transactions;
    private final TransactionTemplate consumption;
    private final JsonMapper json=JsonMapper.builder().addModule(new WebauthnJacksonModule()).build();

    public PlatformAdminLoginService(JdbcTemplate jdbc,PasswordVerification passwords,FactorCryptography crypto, PlatformTransactionManager manager) {
        this.jdbc=jdbc;this.passwords=passwords;this.crypto=crypto;
        this.transactions=new TransactionTemplate(manager);
        this.consumption=new TransactionTemplate(manager);
        this.consumption.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public record LoginChallenge(UUID id,String options) {}

    @Transactional
    public LoginChallenge begin(String email,String password,HttpSession session) {
        if(session.getAttribute("HICH_PLATFORM_SESSION")!=null) throw new IllegalStateException("Log out before authenticating again");
        var verified=passwords.verify(email,password);
        var credential=jdbc.query("""
            SELECT credential_id,credential_id_digest,public_key_cose,aaguid,signature_count,attestation_object,attestation_client_data_json
            FROM platform.eligible_administrator_credentials(?)
            """,(rs,n)->            new Credential(rs.getBytes("credential_id"),rs.getString("credential_id_digest"),
                rs.getBytes("public_key_cose"),rs.getObject("aaguid",UUID.class),rs.getLong("signature_count"),rs.getBytes("attestation_object"),rs.getBytes("attestation_client_data_json")),verified.accountId());
        if(credential.isEmpty()) throw new IllegalStateException("Platform credential unavailable");
        Credential selected=credential.getFirst();
        UUID challengeId=UUID.randomUUID();
        byte[] bindingBytes=UUID.randomUUID().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String binding=crypto.digest(java.util.HexFormat.of().formatHex(bindingBytes));
        session.setAttribute("HICH_PLATFORM_LOGIN_BINDING",binding);
        session.setAttribute("HICH_PLATFORM_LOGIN_ACCOUNT",verified.accountId());
        session.setAttribute("HICH_PLATFORM_LOGIN_CREDENTIAL",selected.digest());

        var rp=rpOperations(verified.accountId(),credential);
        var principal=UsernamePasswordAuthenticationToken.authenticated(verified.accountId().toString(),null,List.of());
        var options=rp.createCredentialRequestOptions(
            new ImmutablePublicKeyCredentialRequestOptionsRequest(principal));
        String optionsJson=json.writeValueAsString(options);
        var optionsRoot=json.readTree(optionsJson);
        String challengeValue=optionsRoot.required("challenge").asText();
        String challengeDigest=crypto.digest(challengeValue);

        boolean created=Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.begin_platform_admin_login_challenge(?,?,?,?,?,?,?,?)
            """,Boolean.class,challengeId,verified.accountId(),selected.digest(),binding,
            "admin.hich.com",challengeDigest,optionsJson,CorrelationIdContext.current()));
        if(!created) throw new IllegalStateException("Platform login denied");
        return new LoginChallenge(challengeId,optionsJson);
    }

    public PlatformSessionContext verify(UUID challengeId,String reply,HttpServletRequest httpRequest,HttpServletResponse httpResponse) {
        HttpSession session=httpRequest.getSession();
        if(session.getAttribute("HICH_PLATFORM_SESSION")!=null) throw new IllegalStateException("Already authenticated");
        PlatformSessionContext completed=null;
        try {
            completed=transactions.execute(status -> verifyConsumed(challengeId,reply,session,httpRequest,httpResponse));
            var authentication=new UsernamePasswordAuthenticationToken(completed,null,
                List.of(new SimpleGrantedAuthority("PLATFORM_SESSION")));
            new ChangeSessionIdAuthenticationStrategy().onAuthentication(authentication,httpRequest,httpResponse);
            var securityContext=SecurityContextHolder.createEmptyContext();
            securityContext.setAuthentication(authentication);
            SecurityContextHolder.setContext(securityContext);
            session.setAttribute("HICH_PLATFORM_SESSION",completed);
            new HttpSessionSecurityContextRepository().saveContext(securityContext,httpRequest,httpResponse);
            return completed;
        } catch(RuntimeException failure) {
            if(completed!=null) {
                try { jdbc.queryForObject("SELECT platform.revoke_own_administrator_session(?,?,?,?)",Boolean.class,
                    completed.sessionId(),completed.accountId(),completed.sessionBindingDigest(),completed.hostname()); }
                catch(RuntimeException revocation) { failure.addSuppressed(revocation); }
            }
            SecurityContextHolder.clearContext();
            session.removeAttribute("HICH_PLATFORM_SESSION");
            session.removeAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
            throw failure;
        } finally {
            session.removeAttribute("HICH_PLATFORM_LOGIN_BINDING");
            session.removeAttribute("HICH_PLATFORM_LOGIN_ACCOUNT");
            session.removeAttribute("HICH_PLATFORM_LOGIN_CREDENTIAL");
        }
    }

    private PlatformSessionContext verifyConsumed(UUID challengeId,String reply,HttpSession session,
            HttpServletRequest httpRequest,HttpServletResponse httpResponse) {
        Object accountValue=session.getAttribute("HICH_PLATFORM_LOGIN_ACCOUNT");
        Object credentialValue=session.getAttribute("HICH_PLATFORM_LOGIN_CREDENTIAL");
        Object bindingValue=session.getAttribute("HICH_PLATFORM_LOGIN_BINDING");
        if(!(accountValue instanceof UUID account)||!(credentialValue instanceof String credentialDigest)
            ||!(bindingValue instanceof String binding))
            throw new IllegalStateException("Platform login denied");
        String options=consumption.execute(status -> jdbc.queryForObject("""
            SELECT platform.consume_platform_admin_login_challenge(?,?,?,?,?)
            """,String.class,challengeId,account,(String)credentialValue,binding,"admin.hich.com"));
        if(options==null||options.isBlank()||reply==null||reply.length()>65536) throw new IllegalStateException("Platform login denied");
        var assertion=json.readValue(reply,new TypeReference<PublicKeyCredential<AuthenticatorAssertionResponse>>(){});
        if(assertion==null||assertion.getRawId()==null) throw new IllegalStateException("Platform login denied");
        String actualDigest=crypto.digest(assertion.getRawId().toBase64UrlString());
        var allowed=json.readTree(options).required("allowCredentials");
        boolean allowedId=false;
        for(var descriptor:allowed) if(descriptor.required("id").asText().equals(assertion.getRawId().toBase64UrlString())) allowedId=true;
        if(!allowedId) throw new IllegalStateException("Platform login denied");
        var credentialRow=loadCredentials(account,true).stream().filter(c->c.digest().equals(actualDigest)).toList();
        if(credentialRow.isEmpty()) throw new IllegalStateException("Platform login denied");
        credentialDigest=actualDigest;
        try {
            PlatformAdminCeremonies.requireContext(assertion);
            var request=requestOptions(options);
            if(assertion==null||assertion.getRawId()==null||assertion.getResponse()==null
                ||!assertion.getId().equals(assertion.getRawId().toBase64UrlString()))
                throw new IllegalStateException("Platform login denied");
            if(!crypto.digest(assertion.getRawId().toBase64UrlString()).equals(credentialDigest))
                throw new IllegalStateException("Platform login denied");
            var rp=rpOperations(account,credentialRow);
            var verified=rp.authenticate(new RelyingPartyAuthenticationRequest(request,assertion));
            if(!verified.getId().equals(user(account).getId()))
                throw new IllegalStateException("Platform login denied");
        } catch(RuntimeException invalid) {
            throw new IllegalStateException("Platform login denied");
        }
        UUID sessionId=challengeId;
        String sessionBinding=crypto.digest(Bytes.random().toBase64UrlString());
        String credentialAttestationDigest=jdbc.queryForObject("""
            SELECT attestation_evidence_digest FROM platform.eligible_administrator_credentials(?) WHERE credential_id_digest=?
            """,String.class,account,credentialDigest);
        boolean created=Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.finish_administrator_login(?,?,?,?,?,?,?,?)
            """,Boolean.class,challengeId,sessionId,account,sessionBinding,"admin.hich.com",
            credentialDigest,credentialAttestationDigest,CorrelationIdContext.current()));
        if(!created) throw new IllegalStateException("Platform login denied");
        var context=new PlatformSessionContext(sessionId,account,sessionBinding,"admin.hich.com");
        return context;
    }

    PublicKeyCredentialRequestOptions requestOptions(String source) {
        var root=json.readTree(source);
        if(root==null||!root.isObject()||!root.has("challenge")||!root.has("rpId"))
            throw new IllegalArgumentException("Invalid WebAuthn challenge");
        var builder=PublicKeyCredentialRequestOptions.builder()
            .challenge(Bytes.fromBase64(root.required("challenge").asText()))
            .rpId(root.required("rpId").asText())
            .userVerification(UserVerificationRequirement.REQUIRED);
        var allowed=new java.util.ArrayList<PublicKeyCredentialDescriptor>();
        for(var descriptor:root.required("allowCredentials")) allowed.add(PublicKeyCredentialDescriptor.builder()
            .type(PublicKeyCredentialType.PUBLIC_KEY).id(Bytes.fromBase64(descriptor.required("id").asText())).build());
        return builder.allowCredentials(allowed).build();
    }

    Webauthn4JRelyingPartyOperations rpOperations(UUID accountId,List<Credential> eligible) {
        return rpOperations(accountId,eligible,null);
    }
    Webauthn4JRelyingPartyOperations rpOperations(UUID accountId,List<Credential> eligible,
            java.util.function.Consumer<CredentialRecord> enrollment) {
        var user=user(accountId);
        var users=new PublicKeyCredentialUserEntityRepository(){
            public PublicKeyCredentialUserEntity findById(Bytes id){return user.getId().equals(id)?user:null;}
            public PublicKeyCredentialUserEntity findByUsername(String name){return user.getName().equals(name)?user:null;}
            public void save(PublicKeyCredentialUserEntity entity){
                if(!user.getId().equals(entity.getId())) throw new IllegalStateException("Unknown administrator");
            }
            public void delete(Bytes id){throw new UnsupportedOperationException();}
        };
        var credentials=new UserCredentialRepository(){
            public void delete(Bytes id){throw new UnsupportedOperationException();}
            public CredentialRecord findByCredentialId(Bytes id){
                return eligible.stream().filter(c->java.util.Arrays.equals(id.getBytes(),c.rawId())).findFirst()
                    .map(c->record(accountId,user,c)).orElse(null);
            }
            public List<CredentialRecord> findByUserId(Bytes id){return user.getId().equals(id)?eligible.stream().map(c->record(accountId,user,c)).toList():List.of();}
            public void save(CredentialRecord record){
                if(enrollment!=null) { enrollment.accept(record); return; }
                var original=eligible.stream().filter(c->java.util.Arrays.equals(c.rawId(),record.getCredentialId().getBytes()))
                    .findFirst().orElseThrow(()->new IllegalStateException("Unknown credential"));
                if(!user.getId().equals(record.getUserEntityUserId())||record.isBackupEligible()||record.isBackupState()
                    ||!record.isUvInitialized()||!java.util.Arrays.equals(original.publicKey(),record.getPublicKey().getBytes()))
                    throw new IllegalStateException("Credential assurance changed");
                boolean saved=Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT platform.update_administrator_credential_state(?,?,?,?,?)",Boolean.class,
                    accountId,original.digest(),original.counter(),record.getSignatureCount(),record.isUvInitialized()));
                if(!saved) throw new IllegalStateException("Concurrent credential change");
            }
        };
        var rp=new Webauthn4JRelyingPartyOperations(users,credentials,
            PublicKeyCredentialRpEntity.builder().id("admin.hich.com").name("Hich ERP Administration").build(),
            Set.of("https://admin.hich.com"));
        rp.setCustomizeRequestOptions(c->c.timeout(Duration.ofMinutes(2))
            .userVerification(UserVerificationRequirement.REQUIRED));
        return rp;
    }

    private static CredentialRecord record(UUID accountId,PublicKeyCredentialUserEntity user,Credential credential){
        return ImmutableCredentialRecord.builder()
            .credentialType(PublicKeyCredentialType.PUBLIC_KEY)
            .credentialId(new Bytes(credential.rawId()))
            .userEntityUserId(user.getId())
            .publicKey(new ImmutablePublicKeyCose(credential.publicKey()))
            .signatureCount(credential.counter()).uvInitialized(true).backupEligible(false).backupState(false)
            .transports(Set.of()).attestationObject(new Bytes(credential.attestation()))
            .attestationClientDataJSON(new Bytes(credential.clientData())).label("Platform administrator")
            .build();
    }

    List<Credential> loadCredentials(UUID account,boolean lock) {
        return jdbc.query("SELECT * FROM platform.eligible_administrator_credentials(?,?)",(rs,n)->
            new Credential(rs.getBytes("credential_id"),rs.getString("credential_id_digest"),rs.getBytes("public_key_cose"),
                rs.getObject("aaguid",UUID.class),rs.getLong("signature_count"),rs.getBytes("attestation_object"),rs.getBytes("attestation_client_data_json")),account,lock);
    }
    static PublicKeyCredentialUserEntity user(UUID accountId) {
        byte[] bytes=ByteBuffer.allocate(16).putLong(accountId.getMostSignificantBits()).putLong(accountId.getLeastSignificantBits()).array();
        return ImmutablePublicKeyCredentialUserEntity.builder().id(new Bytes(bytes)).name(accountId.toString())
            .displayName("Hich platform administrator").build();
    }
    record Credential(byte[] rawId,String digest,byte[] publicKey,UUID aaguid,long counter,byte[] attestation,byte[] clientData){
        public Credential {
            rawId = rawId == null ? null : rawId.clone();
            publicKey = publicKey == null ? null : publicKey.clone();
            attestation = attestation == null ? null : attestation.clone();
            clientData = clientData == null ? null : clientData.clone();
        }
        @Override public byte[] rawId() { return rawId == null ? null : rawId.clone(); }
        @Override public byte[] publicKey() { return publicKey == null ? null : publicKey.clone(); }
        @Override public byte[] attestation() { return attestation == null ? null : attestation.clone(); }
        @Override public byte[] clientData() { return clientData == null ? null : clientData.clone(); }
        @Override public boolean equals(Object value) {
            if (this == value) return true;
            if (!(value instanceof Credential other)) return false;
            return java.util.Arrays.equals(rawId, other.rawId) && java.util.Arrays.equals(publicKey, other.publicKey) && java.util.Arrays.equals(attestation, other.attestation) && java.util.Arrays.equals(clientData, other.clientData) && java.util.Objects.equals(digest, other.digest) && java.util.Objects.equals(aaguid, other.aaguid) && counter == other.counter;
        }
        @Override public int hashCode() {
            return java.util.Objects.hash(java.util.Arrays.hashCode(rawId), java.util.Arrays.hashCode(publicKey), java.util.Arrays.hashCode(attestation), java.util.Arrays.hashCode(clientData), digest, aaguid, counter);
        }
        @Override public String toString() { return "Credential[REDACTED]"; }
    }
}
