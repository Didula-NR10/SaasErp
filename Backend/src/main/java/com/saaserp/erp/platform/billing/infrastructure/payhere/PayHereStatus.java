package com.saaserp.erp.platform.billing.infrastructure.payhere;

import com.saaserp.erp.platform.billing.domain.PaymentAttemptState;

/** Checkout notification codes, not Merchant Retrieval API response codes. */
public enum PayHereStatus {
    SUCCESSFUL, PENDING, CANCELLED, FAILED, CHARGEBACK;

    public static PayHereStatus fromCode(String code) {
        if (code == null) throw new IllegalArgumentException("Invalid PayHere status");
        return switch (code) {
            case "2" -> SUCCESSFUL;
            case "0" -> PENDING;
            case "-1" -> CANCELLED;
            case "-2" -> FAILED;
            case "-3" -> CHARGEBACK;
            default -> throw new IllegalArgumentException("Invalid PayHere status");
        };
    }

    /** A candidate only: checksum validation never authorizes a state transition. */
    public PaymentAttemptState candidateAttemptState() {
        return switch (this) {
            case SUCCESSFUL -> PaymentAttemptState.SUCCEEDED;
            case PENDING -> PaymentAttemptState.PENDING;
            case CANCELLED -> PaymentAttemptState.CANCELLED;
            case FAILED -> PaymentAttemptState.FAILED;
            case CHARGEBACK -> throw new UnsupportedOperationException(
                "PayHere chargeback requires reconciliation and an approved entitlement policy");
        };
    }

    public boolean requiresReconciliation() { return this == CHARGEBACK; }
}
