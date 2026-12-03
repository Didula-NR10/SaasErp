package com.saaserp.erp.platform.billing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

public record BillingMoney(BigDecimal amount, String currency) {
    public static final String SUPPORTED_CURRENCY = "LKR";
    public static final long SCHEMA_MAX_MINOR_UNITS = 999999999999L;

    public BillingMoney {
        if (amount == null || amount.signum() <= 0
                || amount.scale() != 2
                || amount.stripTrailingZeros().scale() < 0
                || !"LKR".equals(currency)) {
            throw new IllegalArgumentException("Invalid billing amount");
        }
    }

    public static BillingMoney fromMinorUnits(long minorUnits, String currency) {
        if (minorUnits <= 0 || minorUnits > SCHEMA_MAX_MINOR_UNITS
                || !"LKR".equals(currency)) {
            throw new IllegalArgumentException("Invalid billing amount");
        }
        return new BillingMoney(BigDecimal.valueOf(minorUnits)
            .movePointLeft(2).setScale(2, RoundingMode.UNNECESSARY), SUPPORTED_CURRENCY);
    }
}
