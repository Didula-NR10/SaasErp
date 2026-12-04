package com.saaserp.erp.platform.billing.infrastructure.payhere;

import com.saaserp.erp.platform.billing.application.PaymentRefund;
import org.springframework.stereotype.Component;

/** Production construction has no enablement switch; controlled transport is a package-private test seam. */
@Component
public final class PayHereRefundProvider implements PaymentRefund {
    private final PayHereMerchantClient controlledClient;
    @org.springframework.beans.factory.annotation.Autowired
    public PayHereRefundProvider(){this.controlledClient=null;}
    PayHereRefundProvider(PayHereMerchantClient controlledClient){this.controlledClient=java.util.Objects.requireNonNull(controlledClient);}
    @Override public boolean executionEnabled(){return controlledClient!=null;}
    @Override public Result refund(Command command){return controlledClient==null?new Result("BLOCKED",null):controlledClient.refundSandbox(command);}
}
