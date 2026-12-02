package com.saaserp.erp.platform.billing.application;

import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.util.UUID;

public interface HostedPaymentRepository {
    BillingPaymentRepository.Reservation reserveHosted(SessionGrant actor, UUID orderId,
        String keyDigest, String requestDigest, String environment, String merchantId, String reference);
    Receipt receiveHosted(String environment, HostedPaymentProvider.Notification notification);
    record Receipt(UUID id, boolean duplicate, boolean conflict, String outcome) { }
}
