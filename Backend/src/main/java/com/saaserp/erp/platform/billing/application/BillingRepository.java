package com.saaserp.erp.platform.billing.application;

import com.saaserp.erp.platform.billing.domain.BillingOrder;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BillingRepository {
    UUID createOrder(SessionGrant actor, UUID companyId, UUID planVersionId,
            String idempotencyDigest, String canonicalRequestDigest,
            long configuredLimitMinorUnits, Instant expiresAt);

    Optional<BillingOrder> getOrder(SessionGrant actor, UUID companyId, UUID orderId);

    Page<BillingOrder> listCompanyOrders(SessionGrant actor, UUID companyId, int page, int size);

    long cancelOrder(SessionGrant actor, UUID companyId, UUID orderId, long expectedVersion,
            String idempotencyDigest, String canonicalRequestDigest);

    record Page<T>(List<T> items, int page, int size, long totalElements) { }
}
