package com.saaserp.erp.platform.billing.domain;

public enum PaymentAttemptState {
    CREATED,
    CHECKOUT_PENDING,
    PENDING,
    UNKNOWN,
    SUCCEEDED,
    FAILED,
    CANCELLED,
    EXPIRED,
    REVIEW
}
