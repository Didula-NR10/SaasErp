package com.saaserp.erp.platform.administration;

import com.webauthn4j.converter.*;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.attestation.AttestationObject;
import com.webauthn4j.data.attestation.authenticator.*;
import com.webauthn4j.data.attestation.statement.*;
import com.webauthn4j.data.extension.authenticator.RegistrationExtensionAuthenticatorOutput;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import tools.jackson.databind.json.JsonMapper;

/** Strictly test-scoped synthetic authenticator; never available to production configuration. */
final class SyntheticAdministratorAuthenticator {
    static final UUID AAGUID_VALUE=UUID.fromString("b7d4f7f5-8a64-4a43-92e6-0d8c9762b6f1");
    static final String RP="admin.hich.com";
    private static final JsonMapper JSON=JsonMapper.builder().build();
    private static final ObjectConverter CONVERTER=new ObjectConverter();
    final KeyPair key;
    final byte[] id=new byte[32];
    final AtomicLong counter=new AtomicLong();
    SyntheticAdministratorAuthenticator() throws Exception {
        var generator=KeyPairGenerator.getInstance("EC");generator.initialize(new ECGenParameterSpec("secp256r1"));
        key=generator.generateKeyPair();new SecureRandom().nextBytes(id);
    }
    String registration(String options,boolean trusted) throws Exception {
        var root=JSON.readTree(options);
        byte[] client=client("webauthn.create",root.required("challenge").asText(),"https://"+RP);
        var credential=new AttestedCredentialData(new AAGUID(AAGUID_VALUE),id,EC2COSEKey.create((ECPublicKey)key.getPublic(),COSEAlgorithmIdentifier.ES256));
        var data=new AuthenticatorData<RegistrationExtensionAuthenticatorOutput>(hash(RP.getBytes(StandardCharsets.UTF_8)),
            (byte)(AuthenticatorData.BIT_UP|AuthenticatorData.BIT_UV|AuthenticatorData.BIT_AT),0,credential);
        byte[] authData=new AuthenticatorDataConverter(CONVERTER).convert(data);
        var signature=Signature.getInstance("SHA256withECDSA");signature.initSign(trusted?attestationKey():key.getPrivate());
        signature.update(authData);signature.update(hash(client));
        var statement=new PackedAttestationStatement(COSEAlgorithmIdentifier.ES256,signature.sign(),
            trusted?new AttestationCertificatePath(List.of(certificate("attestation.pem"))):null);
        var attestation=new AttestationObjectConverter(CONVERTER).convertToBytes(new AttestationObject(data,statement));
        return JSON.writeValueAsString(Map.of("id",b64(id),"rawId",b64(id),"type","public-key","response",
            Map.of("clientDataJSON",b64(client),"attestationObject",b64(attestation),"transports",List.of("usb")),"clientExtensionResults",Map.of()));
    }
    String assertion(String options,boolean valid,String origin,String rp) throws Exception {
        return assertion(options,valid,origin,rp,counter.incrementAndGet());
    }
    String assertion(String options,boolean valid,String origin,String rp,long count) throws Exception {
        byte[] client=client("webauthn.get",JSON.readTree(options).required("challenge").asText(),origin);
        byte[] authData=new AuthenticatorDataConverter(CONVERTER).convert(new AuthenticatorData<>(hash(rp.getBytes(StandardCharsets.UTF_8)),
            (byte)(AuthenticatorData.BIT_UP|AuthenticatorData.BIT_UV),count));
        var signature=Signature.getInstance("SHA256withECDSA");signature.initSign(key.getPrivate());signature.update(authData);signature.update(hash(client));
        byte[] signed=signature.sign();if(!valid)signed[signed.length-1]^=1;
        return JSON.writeValueAsString(Map.of("id",b64(id),"rawId",b64(id),"type","public-key","response",
            Map.of("clientDataJSON",b64(client),"authenticatorData",b64(authData),"signature",b64(signed)),"clientExtensionResults",Map.of()));
    }
    static X509Certificate certificate(String name) throws Exception {
        try(var input=SyntheticAdministratorAuthenticator.class.getResourceAsStream("/administrator-authenticator/"+name)) {
            return (X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(input);
        }
    }
    private static PrivateKey attestationKey() throws Exception {
        try(var input=SyntheticAdministratorAuthenticator.class.getResourceAsStream("/administrator-authenticator/TEST-ONLY-attestation-key.pem")) {
            String pem=new String(input.readAllBytes(),StandardCharsets.US_ASCII).replaceAll("-----[^-]+-----","").replaceAll("\\s","");
            return KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
        }
    }
    private static byte[] client(String type,String challenge,String origin) {
        return JSON.writeValueAsBytes(Map.of("type",type,"challenge",challenge,"origin",origin,"crossOrigin",false));
    }
    static byte[] hash(byte[] value) throws Exception {return MessageDigest.getInstance("SHA-256").digest(value);}
    static String b64(byte[] value) {return Base64.getUrlEncoder().withoutPadding().encodeToString(value);}
}
