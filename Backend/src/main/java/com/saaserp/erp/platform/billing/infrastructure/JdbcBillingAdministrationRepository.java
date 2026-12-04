package com.saaserp.erp.platform.billing.infrastructure;

import com.saaserp.erp.platform.billing.application.*;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import com.saaserp.erp.platform.audit.application.CorrelationIdContext;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class JdbcBillingAdministrationRepository implements BillingAdministrationRepository {
    private final JdbcTemplate jdbc;
    private final JsonMapper json=JsonMapper.builder().build();
    public JdbcBillingAdministrationRepository(JdbcTemplate jdbc){this.jdbc=jdbc;}
    @Override public Map<String,Object> read(PlatformSessionContext actor,String kind,UUID company,String state,int page,int size) {
        return decode(jdbc.queryForObject("SELECT billing.admin_billing_read(?,?,?,?,?,?,?,?,?,?)::text",String.class,
            actor.sessionId(),actor.accountId(),actor.sessionBindingDigest(),actor.hostname(),kind,company,state,page,size,CorrelationIdContext.current()));
    }
    @Override public Map<String,Object> command(PlatformSessionContext actor,String operation,UUID target,long version,String reason,UUID step,String idempotency) {
        return decode(jdbc.queryForObject("SELECT billing.admin_billing_command(?,?,?,?,?,?,?,?,?,?,?)::text",String.class,
            actor.sessionId(),actor.accountId(),actor.sessionBindingDigest(),actor.hostname(),operation,target,version,reason,step,idempotency,CorrelationIdContext.current()));
    }
    @Override public String complete(UUID attempt,UUID token,PaymentRefund.Result result) {
        return jdbc.queryForObject("SELECT billing.complete_admin_refund(?,?,?,?,?)",String.class,attempt,token,result.outcome(),result.refundReference(),CorrelationIdContext.current());
    }
    @Override public int recover(){return jdbc.queryForObject("SELECT billing.recover_admin_refunds(?)",Integer.class,CorrelationIdContext.current());}
    private Map<String,Object> decode(String value){return json.readValue(value,new TypeReference<Map<String,Object>>(){});}
}
