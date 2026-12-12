package com.saaserp.erp.platform.administration.infrastructure;

import com.saaserp.erp.platform.administration.application.CustomerDecisionRepository;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcCustomerDecisionRepository implements CustomerDecisionRepository {
    private final JdbcTemplate jdbc;
    public JdbcCustomerDecisionRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override
    public boolean decide(PlatformSessionContext session, UUID accountId, long expectedVersion,
                          String action, String reasonCode, String idempotencyDigest) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT platform.decide_customer_registration(?,?,?,?,?,?,?,?,?,?)
                """, Boolean.class, session.sessionId(), session.accountId(), session.sessionBindingDigest(),
                session.hostname(), accountId, expectedVersion, action, reasonCode, idempotencyDigest, UUID.randomUUID()));
    }
}
