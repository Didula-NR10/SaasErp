package com.saaserp.erp.shared.tenant.application.credential;

import javax.crypto.SecretKey;

/** Operator-controlled, database/purpose-scoped key custody. Never a shared web/worker keyring. */
public interface CredentialKeys {
    String database();
    CredentialBinding.Purpose purpose();
    String activeVersion();
    /** Missing, disabled, revoked or unavailable versions must reject, never substitute. */
    SecretKey resolve(String version);
    /** Durable globally unique 96-bit nonce for this exact key; no reset/reuse after restore. */
    byte[] reserveNonce(String version);
}
