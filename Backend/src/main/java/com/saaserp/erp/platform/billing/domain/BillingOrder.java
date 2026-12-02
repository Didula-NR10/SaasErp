package com.saaserp.erp.platform.billing.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record BillingOrder(
        UUID id,
        UUID accountId,
        UUID companyId,
        UUID planVersionId,
        String productCode,
        String planCode,
        String planName,
        BigDecimal amount,
        String currency,
        int subscriptionTermSeconds,
        BillingOrderState state,
        long version,
        Instant createdAt,
        Instant expiresAt) {
    public BillingOrder {
        if (id == null || accountId == null || companyId == null || planVersionId == null
                || amount == null || amount.scale() != 2 || amount.signum() <= 0
                || !"LKR".equals(currency) || subscriptionTermSeconds != 2592000
                || state == null || version < 1 || createdAt == null || expiresAt == null) {
            throw new IllegalArgumentException("Invalid billing order");
        }
    }

    public BillingOrder withState(BillingOrderState resultingState, long resultingVersion) {
        return new BillingOrder(id, accountId, companyId, planVersionId, productCode, planCode,
            planName, amount, currency, subscriptionTermSeconds, resultingState, resultingVersion,
            createdAt, expiresAt);
    }
}
