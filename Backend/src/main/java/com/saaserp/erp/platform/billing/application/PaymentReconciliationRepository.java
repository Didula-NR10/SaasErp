package com.saaserp.erp.platform.billing.application;

import java.util.Optional;
import java.util.UUID;

public interface PaymentReconciliationRepository {
    Optional<Claim> claim(UUID worker, String merchantId);
    String complete(Claim claim, PaymentRetrieval.Result result);
    boolean acquireMerchantRequest(String merchantId);

    record Claim(UUID attemptId, UUID worker, UUID leaseToken, long revision, String orderReference) { }
}
