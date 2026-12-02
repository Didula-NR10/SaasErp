package com.saaserp.erp.platform.billing.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record BillingPaymentAttempt(
        UUID id,
        UUID orderId,
        int attemptNumber,
        String providerCode,
        String providerEnvironment,
        String providerOrderReference,
        BigDecimal amount,
        String currency,
        PaymentAttemptState state,
        long version,
        Instant createdAt,
        Instant expiresAt) {
    public BillingPaymentAttempt {
        if (id == null || orderId == null || attemptNumber < 1
                || !"INTERNAL_SIMULATOR".equals(providerCode)
                || !java.util.Set.of("TEST", "DEVELOPMENT").contains(providerEnvironment)
                || providerOrderReference == null
                || !providerOrderReference.matches("sim-[a-f0-9-]{36}")
                || amount == null || amount.scale() != 2 || amount.signum() <= 0
                || !"LKR".equals(currency) || state == null || version < 1
                || createdAt == null || expiresAt == null || !expiresAt.isAfter(createdAt)) {
            throw new IllegalArgumentException("Invalid simulated payment attempt");
        }
    }
}
