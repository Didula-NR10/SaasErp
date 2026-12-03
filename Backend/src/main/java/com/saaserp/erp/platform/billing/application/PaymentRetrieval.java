package com.saaserp.erp.platform.billing.application;

import java.math.BigDecimal;
import java.util.List;

/** Independent Merchant API evidence. Callback identifiers are never retrieval inputs. */
public interface PaymentRetrieval {
    String merchantId();
    Result retrieve(String serverOrderReference);

    record Transaction(String id, String orderReference, BigDecimal amount, String currency, String status) {
        @Override public String toString() { return "RetrievedTransaction[REDACTED]"; }
    }
    record Result(String merchantId, String environment, String outcome, List<Transaction> transactions) {
        public Result { transactions = List.copyOf(transactions); }
        @Override public String toString() { return "RetrievalEvidence[REDACTED]"; }
    }
}
