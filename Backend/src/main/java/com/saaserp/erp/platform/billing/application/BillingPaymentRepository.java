package com.saaserp.erp.platform.billing.application;

import com.saaserp.erp.platform.billing.domain.BillingPaymentAttempt;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.util.Optional;
import java.util.UUID;

public interface BillingPaymentRepository {
    Reservation reserve(SessionGrant actor, UUID companyId, UUID orderId,
            String idempotencyDigest, String canonicalRequestDigest,
            String providerEnvironment, String providerOrderReference);

    long finishCheckout(BillingPaymentAttempt attempt, String state, String outcome);

    Optional<BillingPaymentAttempt> getAttempt(
            SessionGrant actor, UUID companyId, UUID orderId, UUID attemptId);

    record Reservation(BillingPaymentAttempt attempt, boolean createdNew) { }
}
