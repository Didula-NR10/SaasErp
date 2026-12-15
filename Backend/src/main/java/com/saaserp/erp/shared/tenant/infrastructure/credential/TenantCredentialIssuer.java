package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import org.postgresql.util.PasswordUtil;
import com.saaserp.erp.shared.tenant.application.credential.*;

/** Privileged non-HTTP assembly only; no Spring registration or runtime credentials API. */
public final class TenantCredentialIssuer {
    private final SecureRandom random;
    private final TenantCredentialCipher cipher;
    public TenantCredentialIssuer(TenantCredentialCipher cipher) { this(cipher, new SecureRandom()); }
    TenantCredentialIssuer(TenantCredentialCipher cipher, SecureRandom random) { this.cipher = cipher; this.random = random; }
    public Issued issue(CredentialBinding binding) {
        byte[] entropy = new byte[32]; char[] password = null;
        try {
            random.nextBytes(entropy);
            byte[] encoded = Base64.getUrlEncoder().withoutPadding().encode(entropy);
            password = new char[encoded.length];
            for (int i = 0; i < encoded.length; i++) password[i] = (char) encoded[i];
            Arrays.fill(encoded, (byte) 0);
            try (CredentialSecret secret = new CredentialSecret(password)) {
                String verifier = PasswordUtil.encodeScramSha256(password);
                return new Issued(cipher.seal(binding, secret), verifier);
            }
        } catch (Exception failure) { throw new IllegalStateException("Tenant credential issuance rejected"); }
        finally { Arrays.fill(entropy, (byte) 0); if (password != null) Arrays.fill(password, '\0'); }
    }
    public static final class Issued {
        private final EncryptedCredential envelope;
        private final String verifier;
        private Issued(EncryptedCredential envelope, String verifier) { this.envelope = envelope; this.verifier = verifier; }
        public EncryptedCredential envelope() { return envelope; }
        /** Sensitive SCRAM verifier; send only to the fixed privileged capability over authenticated TLS. */
        public String verifierForDatabase() { return verifier; }
        @Override public String toString() { return "IssuedCredential[REDACTED]"; }
    }
}
