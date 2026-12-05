package com.saaserp.erp.shared.tenant.application.credential;

import java.util.Arrays;

/** Purpose-specific short-lived plaintext; callers wipe their own copies as well. */
public final class CredentialSecret implements AutoCloseable {
    private final char[] value;
    private boolean closed;
    public CredentialSecret(char[] value) {
        if (value == null || value.length < 1 || value.length > 256) throw new IllegalArgumentException("Invalid credential secret");
        this.value = value.clone();
    }
    public synchronized char[] copy() {
        if (closed) throw new IllegalStateException("Credential secret unavailable");
        return value.clone();
    }
    @Override public synchronized void close() { Arrays.fill(value, '\0'); closed = true; }
    @Override public String toString() { return "CredentialSecret[REDACTED]"; }
}
