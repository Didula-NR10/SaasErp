package com.saaserp.erp.platform.billing.application;

import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import java.util.Map;
import java.util.UUID;

public interface BillingAdministrationRepository {
    Map<String,Object> read(PlatformSessionContext actor,String kind,UUID company,String state,int page,int size);
    Map<String,Object> command(PlatformSessionContext actor,String operation,UUID target,long version,String reason,UUID stepUp,String idempotency);
    String complete(UUID attempt,UUID token,PaymentRefund.Result result);
    int recover();
}
