package com.saaserp.erp.platform.billing.application;

import java.math.BigDecimal;
import java.time.Instant;

public record VerifiedPaymentEvent(
        String eventId,
        String eventDigest,
        String payloadDigest,
        String keyId,
        Instant issuedAt,
        String providerOrderReference,
        String providerTransactionReference,
        BigDecimal amount,
        String currency,
        String state) { }
