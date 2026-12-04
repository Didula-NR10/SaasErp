package com.saaserp.erp.platform.billing.domain;

public enum BillingOrderState {
    PENDING_PAYMENT,
    CANCELLED,
    EXPIRED,
    SIMULATED_PAYMENT_VERIFIED,
    PAYMENT_VERIFIED,
    PAYMENT_REVIEW,
    SIMULATED_PAYMENT_REVIEW
}
