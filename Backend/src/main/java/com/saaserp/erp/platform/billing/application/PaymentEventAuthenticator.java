package com.saaserp.erp.platform.billing.application;

import java.time.Instant;

public interface PaymentEventAuthenticator {
    VerifiedPaymentEvent verify(
            byte[] rawPayload, String keyId, Instant issuedAt, String signature);
}
