package com.saaserp.erp.platform.identity.domain;

import java.util.UUID;

public interface PlatformSessionPrincipal {
    UUID sessionId();
    UUID accountId();
    String sessionBindingDigest();
    String hostname();
}
