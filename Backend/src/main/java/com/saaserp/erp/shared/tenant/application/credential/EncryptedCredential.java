package com.saaserp.erp.shared.tenant.application.credential;

import java.util.Objects;

/** Storage envelope, never an HTTP response. Does not expose material through diagnostics. */
public final class EncryptedCredential {
    private final CredentialBinding binding;
    private final String keyVersion;
    private final byte[] nonce;
    private final byte[] ciphertext;
    public EncryptedCredential(CredentialBinding binding, String keyVersion, byte[] nonce, byte[] ciphertext) {
        this.binding = Objects.requireNonNull(binding);
        if (keyVersion == null || !keyVersion.matches("[a-zA-Z0-9_-]{1,64}")
                || nonce == null || nonce.length != 12 || ciphertext == null
                || ciphertext.length < 16 || ciphertext.length > 1040) {
            throw new IllegalArgumentException("Invalid encrypted credential envelope");
        }
        this.keyVersion = keyVersion; this.nonce = nonce.clone(); this.ciphertext = ciphertext.clone();
    }
    public CredentialBinding binding() { return binding; }
    public String keyVersion() { return keyVersion; }
    public byte[] nonce() { return nonce.clone(); }
    public byte[] ciphertext() { return ciphertext.clone(); }
    @Override public String toString() { return "EncryptedCredential[REDACTED]"; }
}
