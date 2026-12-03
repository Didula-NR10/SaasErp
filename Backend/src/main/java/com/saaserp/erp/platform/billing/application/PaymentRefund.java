package com.saaserp.erp.platform.billing.application;

import java.math.BigDecimal;

/** Trusted immutable capture identity only; no caller-provided provider URL or credentials. */
public interface PaymentRefund {
    boolean executionEnabled();
    Result refund(Command command);
    record Command(String merchantId,String paymentReference,BigDecimal amount,String currency) {
        @Override public String toString(){return "RefundCommand[REDACTED]";}
    }
    record Result(String outcome,String refundReference) {
        public Result {
            if(!java.util.Set.of("BLOCKED","SUCCEEDED","UNKNOWN").contains(outcome))
                throw new IllegalArgumentException("Invalid refund outcome");
        }
        @Override public String toString(){return "RefundResult["+outcome+"]";}
    }
}
