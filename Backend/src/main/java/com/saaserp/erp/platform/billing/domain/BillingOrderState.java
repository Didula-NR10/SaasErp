package com.saaserp.erp.platform.billing.domain;

public enum BillingOrderState {
    PENDING_PAYMENT,
    CANCELLED,
    EXPIRED,
    SIMULATED_PAYMENT_VERIFIED,
    SIMULATED_PAYMENT_REVIEW
}
