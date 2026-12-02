package com.saaserp.erp.platform.billing.application;

import java.math.BigDecimal;

public interface PaymentGateway {
    String providerCode();

    String environment();

    CheckoutResult initiate(CheckoutRequest request);

    RetrievalResult retrieve(String providerOrderReference);

    record CheckoutRequest(
            String providerOrderReference,
            BigDecimal amount,
            String currency) { }

    record CheckoutResult(String state, String outcome) { }

    record RetrievalResult(
            String providerCode,
            String environment,
            String providerOrderReference,
            String providerTransactionReference,
            BigDecimal amount,
            String currency,
            String state,
            String evidenceDigest) { }

    final class OutcomeUnknown extends RuntimeException {
        public OutcomeUnknown(Throwable cause) {
            super("Payment provider initiation outcome is unknown", cause);
        }
    }
}
