package com.saaserp.erp.platform.billing.api;

import com.saaserp.erp.platform.billing.domain.BillingOrder;
import com.saaserp.erp.platform.billing.domain.BillingPaymentAttempt;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class BillingDtos {
    private BillingDtos() { }

    public record CreateOrderRequest(
            @NotNull UUID companyId,
            @NotNull UUID planVersionId) { }

    public record CancelOrderRequest(@Positive long expectedVersion) { }

    public record PaymentAttempt(
            UUID id,
            UUID orderId,
            int attemptNumber,
            String provider,
            String state,
            BigDecimal amount,
            String currency,
            long version,
            Instant createdAt,
            Instant expiresAt) {
        public static PaymentAttempt from(BillingPaymentAttempt attempt) {
            return new PaymentAttempt(attempt.id(), attempt.orderId(), attempt.attemptNumber(),
                attempt.providerCode(), attempt.state().name(), attempt.amount(),
                attempt.currency(), attempt.version(), attempt.createdAt(), attempt.expiresAt());
        }
    }

    public record Order(
            UUID id,
            UUID companyId,
            UUID planVersionId,
            String productCode,
            String planCode,
            String planName,
            BigDecimal amount,
            String currency,
            int subscriptionTermSeconds,
            String state,
            long version,
            Instant createdAt,
            Instant expiresAt) {
        public static Order from(BillingOrder order) {
            return new Order(order.id(), order.companyId(), order.planVersionId(),
                order.productCode(), order.planCode(), order.planName(), order.amount(),
                order.currency(), order.subscriptionTermSeconds(), order.state().name(),
                order.version(), order.createdAt(), order.expiresAt());
        }
    }

    public record Page<T>(java.util.List<T> items, int page, int size, long totalElements) { }
}
