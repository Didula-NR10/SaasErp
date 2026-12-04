package com.saaserp.erp.platform.billing.infrastructure;

import com.saaserp.erp.platform.billing.application.SubscriptionRepository;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.audit.application.CorrelationIdContext;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcSubscriptionRepository implements SubscriptionRepository {
    private final JdbcTemplate jdbc;
    public JdbcSubscriptionRepository(JdbcTemplate jdbc){this.jdbc=jdbc;}
    @Override public UUID allocate(SessionGrant actor,UUID order) {
        return JdbcBillingRepository.retryRolledBackStatement(()->jdbc.queryForObject(
            "SELECT billing.allocate_owned_subscription(?,?,?,?,?,?)",UUID.class,actor.id(),actor.accountId(),actor.companyId(),actor.hostname(),order,CorrelationIdContext.current()));
    }
    @Override public Optional<Status> status(SessionGrant actor,UUID order) {
        return jdbc.query("SELECT * FROM billing.owned_subscription_status(?,?,?,?,?)",(rs,row)->new Status(
            rs.getObject("period_id",UUID.class),rs.getString("product_code"),rs.getObject("plan_version_id",UUID.class),
            rs.getString("period_state"),rs.getTimestamp("valid_from")==null?null:rs.getTimestamp("valid_from").toInstant(),
            rs.getTimestamp("valid_until")==null?null:rs.getTimestamp("valid_until").toInstant()),
            actor.id(),actor.accountId(),actor.companyId(),actor.hostname(),order).stream().findFirst();
    }
    @Override public boolean permitsLimit(SessionGrant actor,String permission,String product,Limit limit,long requestedTotal) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT billing.check_plan_limit(?,?,?,?,?,?,?,?)",Boolean.class,
            actor.id(),actor.accountId(),actor.companyId(),actor.hostname(),permission,product,limit.name(),requestedTotal));
    }
    @Override public boolean permits(SessionGrant actor,String permission,String product,String feature,long requestedTotal) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT billing.check_plan_entitlement(?,?,?,?,?,?,?,?)",Boolean.class,
            actor.id(),actor.accountId(),actor.companyId(),actor.hostname(),permission,product,feature,requestedTotal));
    }
}
