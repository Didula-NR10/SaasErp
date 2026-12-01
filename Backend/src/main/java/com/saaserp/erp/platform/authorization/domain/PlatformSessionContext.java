package com.saaserp.erp.platform.authorization.domain;

import com.saaserp.erp.platform.identity.domain.PlatformSessionPrincipal;
import java.util.Objects;
import java.util.UUID;

public record PlatformSessionContext(UUID sessionId, UUID accountId, String sessionBindingDigest, String hostname)
        implements PlatformSessionPrincipal, java.io.Serializable {
    @Override public String toString() { return "PlatformSessionContext[REDACTED]"; }

    public PlatformSessionContext {
        Objects.requireNonNull(sessionId);
        Objects.requireNonNull(accountId);
        if (sessionBindingDigest == null || !sessionBindingDigest.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Invalid platform session binding");
        }
        if (hostname == null || hostname.isBlank() || hostname.length() > 253) {
            throw new IllegalArgumentException("Invalid platform hostname");
        }
    }
}
