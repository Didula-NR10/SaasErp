package com.saaserp.erp.platform.administration;

import com.saaserp.erp.platform.audit.application.CorrelationIdContext;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import com.saaserp.erp.platform.identity.application.FactorCryptography;
import com.saaserp.erp.platform.identity.application.PasswordVerification;
import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.converter.AttestationObjectConverter;
import com.webauthn4j.converter.util.ObjectConverter;
import jakarta.servlet.http.HttpSession;
import java.time.Duration;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.web.webauthn.api.*;
import org.springframework.security.web.webauthn.management.*;
import org.springframework.security.web.webauthn.jackson.WebauthnJacksonModule;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** All success evidence originates in the server-side WebAuthn verifier. */
@Service
public class PlatformAdminCeremonies {
    private final JdbcTemplate jdbc;
    private final PlatformAdminLoginService login;
    private final FactorCryptography crypto;
    private final PasswordVerification passwords;
    private final WebAuthnManager manager;
    private final TransactionTemplate transactions, consumption;
    private final JsonMapper json=JsonMapper.builder().addModule(new WebauthnJacksonModule()).build();

    public PlatformAdminCeremonies(JdbcTemplate jdbc,PlatformAdminLoginService login,FactorCryptography crypto,
            PasswordVerification passwords,WebAuthnManager manager,PlatformTransactionManager transactions) {
        this.jdbc=jdbc;this.login=login;this.crypto=crypto;this.passwords=passwords;this.manager=manager;
        this.transactions=new TransactionTemplate(transactions);
        this.consumption=new TransactionTemplate(transactions);
        this.consumption.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    public record Challenge(UUID id,String options) {}
    private record Consumed(UUID account,UUID reference,String options) {}

    public Challenge enrollmentOptions(String purpose,String token,String email,UUID invitation,HttpSession session) {
        if(!Set.of("BOOTSTRAP","INVITATION").contains(purpose)||token==null||token.length()!=43)
            throw new IllegalArgumentException("Enrollment denied");
        String normalized=email.strip().toLowerCase(Locale.ROOT);
        if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT platform.administrator_enrollment_authorized(?,?,?,?)",Boolean.class,
            purpose,crypto.digest(token),invitation,normalized))) throw new IllegalStateException("Enrollment denied");
        UUID account=UUID.randomUUID();
        String options=json.writeValueAsString(creation(account,Bytes.random(),normalized));
        return begin(purpose,account,binding(session),crypto.digest(token),invitation,options);
    }

    public boolean enroll(UUID challenge,String purpose,String token,String email,String password,String reply,HttpSession session) {
        String context=crypto.digest(token);
        var consumed=consume(challenge,purpose,binding(session),context);
        return Boolean.TRUE.equals(transactions.execute(status -> {
            var optionsRoot=json.readTree(consumed.options());
            String boundEmail=optionsRoot.required("user").required("name").asText();
            if(!boundEmail.equals(email.strip().toLowerCase(Locale.ROOT))) throw new IllegalStateException("Enrollment subject changed");
            var options=creation(consumed.account(),Bytes.fromBase64(optionsRoot.required("challenge").asText()),boundEmail);
            var credential=json.readValue(reply,new TypeReference<PublicKeyCredential<AuthenticatorAttestationResponse>>(){});
            requireContext(credential);
            var saved=new java.util.concurrent.atomic.AtomicReference<CredentialRecord>();
            var rp=login.rpOperations(consumed.account(),List.of(),saved::set);
            rp.setWebAuthnManager(manager);
            CredentialRecord verified=rp.registerCredential(new ImmutableRelyingPartyRegistrationRequest(options,
                new RelyingPartyPublicKey(credential,"Platform administrator")));
            if(saved.get()!=verified) throw new IllegalStateException("Registration state was not saved");
            // These values are authoritative only after the strict manager has verified the complete attestation.
            var attestation=new AttestationObjectConverter(new ObjectConverter()).convert(verified.getAttestationObject().getBytes());
            var data=attestation.getAuthenticatorData();
            if(!data.isFlagUV()||data.isFlagBE()||data.isFlagBS()) throw new IllegalStateException("Hardware assurance required");
            UUID aaguid=UUID.fromString(data.getAttestedCredentialData().getAaguid().toString());
            String credentialId=verified.getCredentialId().toBase64UrlString();
            return jdbc.queryForObject("SELECT platform.finish_administrator_enrollment(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",Boolean.class,
                challenge,purpose,context,email.strip().toLowerCase(Locale.ROOT),passwords.encode(password),crypto.digest(credentialId),
                verified.getCredentialId().getBytes(),verified.getPublicKey().getBytes(),
                crypto.digest(Base64.getUrlEncoder().withoutPadding().encodeToString(verified.getAttestationObject().getBytes())),
                attestation.getFormat(),aaguid,verified.getSignatureCount(),verified.getAttestationObject().getBytes(),
                verified.getAttestationClientDataJSON().getBytes(),CorrelationIdContext.current());
        }));
    }

    Challenge stepUpOptions(PlatformSessionContext session,UUID step,String options) {
        return begin("STEP_UP",session.accountId(),session.sessionBindingDigest(),sessionContext(session),step,options);
    }
    String assertionOptions(PlatformSessionContext session) {
        var credentials=login.loadCredentials(session.accountId(),false);
        // Step-up must use the credential that established this privileged session.
        String digest=jdbc.queryForObject("SELECT platform.administrator_session_credential(?,?,?,?)",String.class,
            session.sessionId(),session.accountId(),session.sessionBindingDigest(),session.hostname());
        credentials=credentials.stream().filter(c->c.digest().equals(digest)).toList();
        if(credentials.isEmpty()) throw new IllegalStateException("Platform session unavailable");
        var rp=login.rpOperations(session.accountId(),credentials);
        var authentication=UsernamePasswordAuthenticationToken.authenticated(session.accountId().toString(),null,List.of());
        return json.writeValueAsString(rp.createCredentialRequestOptions(new ImmutablePublicKeyCredentialRequestOptionsRequest(authentication)));
    }
    public boolean verifyStepUp(PlatformSessionContext session,UUID challenge,String reply) {
        var consumed=consume(challenge,"STEP_UP",session.sessionBindingDigest(),sessionContext(session));
        return Boolean.TRUE.equals(transactions.execute(status -> {
            var credential=json.readValue(reply,new TypeReference<PublicKeyCredential<AuthenticatorAssertionResponse>>(){});
            requireContext(credential);
            String rawId=credential.getRawId().toBase64UrlString();
            boolean allowed=false;
            for(var descriptor:json.readTree(consumed.options()).required("allowCredentials"))
                if(descriptor.required("id").asText().equals(rawId)) allowed=true;
            if(!allowed||!consumed.account().equals(session.accountId())) throw new IllegalStateException("Step-up denied");
            var credentials=login.loadCredentials(session.accountId(),true).stream()
                .filter(c->c.digest().equals(crypto.digest(rawId))).toList();
            if(credentials.isEmpty()) throw new IllegalStateException("Step-up denied");
            var verified=login.rpOperations(session.accountId(),credentials).authenticate(
                new RelyingPartyAuthenticationRequest(login.requestOptions(consumed.options()),credential));
            if(!verified.getId().equals(PlatformAdminLoginService.user(session.accountId()).getId()))
                throw new IllegalStateException("Step-up denied");
            return jdbc.queryForObject("SELECT platform.finish_administrator_step_up(?,?,?,?,?)",Boolean.class,
                challenge,session.sessionId(),session.accountId(),session.sessionBindingDigest(),session.hostname());
        }));
    }
    private Challenge begin(String purpose,UUID account,String binding,String context,UUID reference,String options) {
        UUID id="STEP_UP".equals(purpose)?reference:UUID.randomUUID();
        jdbc.queryForObject("SELECT platform.begin_administrator_ceremony(?,?,?,?,?,?,?)",Object.class,
            id,account,purpose,binding,context,reference,options);
        return new Challenge(id,options);
    }
    private Consumed consume(UUID challenge,String purpose,String binding,String context) {
        var rows=consumption.execute(status -> jdbc.query("SELECT * FROM platform.consume_administrator_ceremony(?,?,?,?)",
            (rs,n)->new Consumed(rs.getObject("account_id",UUID.class),rs.getObject("reference_id",UUID.class),rs.getString("options_json")),
            challenge,purpose,binding,context));
        if(rows==null||rows.size()!=1) throw new IllegalStateException("Ceremony unavailable");
        return rows.getFirst();
    }
    private String sessionContext(PlatformSessionContext session) {return crypto.digest(session.sessionId()+":"+session.sessionBindingDigest());}
    private String binding(HttpSession session) {
        Object binding=session.getAttribute("HICH_PLATFORM_ENROLLMENT_BINDING");
        if(binding instanceof String value) return value;
        String value=crypto.digest(Bytes.random().toBase64UrlString());
        session.setAttribute("HICH_PLATFORM_ENROLLMENT_BINDING",value);
        return value;
    }
    private PublicKeyCredentialCreationOptions creation(UUID account,Bytes challenge,String email) {
        return PublicKeyCredentialCreationOptions.builder()
            .rp(PublicKeyCredentialRpEntity.builder().id("admin.hich.com").name("Hich ERP Administration").build())
            .user(ImmutablePublicKeyCredentialUserEntity.builder().id(PlatformAdminLoginService.user(account).getId())
                .name(email).displayName("Hich platform administrator").build()).challenge(challenge)
            .pubKeyCredParams(PublicKeyCredentialParameters.ES256,PublicKeyCredentialParameters.RS256)
            .timeout(Duration.ofMinutes(2)).attestation(AttestationConveyancePreference.DIRECT)
            .authenticatorSelection(AuthenticatorSelectionCriteria.builder().residentKey(ResidentKeyRequirement.PREFERRED)
                .userVerification(UserVerificationRequirement.REQUIRED).build()).build();
    }
    static void requireContext(PublicKeyCredential<?> credential) {
        if(credential==null||credential.getRawId()==null||credential.getResponse()==null
            ||!credential.getRawId().toBase64UrlString().equals(credential.getId())
            ||!PublicKeyCredentialType.PUBLIC_KEY.equals(credential.getType())
            ||credential.getResponse().getClientDataJSON()==null) throw new IllegalStateException("Invalid credential");
        var client=JsonMapper.builder().build().readTree(credential.getResponse().getClientDataJSON().getBytes());
        if(client.has("topOrigin")||(client.has("crossOrigin")&&(!client.get("crossOrigin").isBoolean()
            ||client.get("crossOrigin").asBoolean()))) throw new IllegalStateException("Invalid client context");
    }
}
