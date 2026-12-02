package com.saaserp.erp.platform.billing.infrastructure;

import com.saaserp.erp.platform.billing.application.BillingRepository;
import com.saaserp.erp.platform.billing.application.HostedPaymentRepository;
import com.saaserp.erp.platform.billing.application.HostedPaymentProvider;
import com.saaserp.erp.platform.billing.application.BillingPaymentRepository;
import com.saaserp.erp.platform.billing.application.PaymentEventRepository;
import com.saaserp.erp.platform.billing.application.PaymentGateway;
import com.saaserp.erp.platform.billing.application.VerifiedPaymentEvent;
import com.saaserp.erp.platform.billing.domain.BillingPaymentAttempt;
import com.saaserp.erp.platform.billing.domain.PaymentAttemptState;
import com.saaserp.erp.platform.billing.domain.BillingOrder;
import com.saaserp.erp.platform.billing.domain.BillingOrderState;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcBillingRepository implements
        BillingRepository, BillingPaymentRepository, PaymentEventRepository, HostedPaymentRepository {
    private final JdbcTemplate jdbc;

    public JdbcBillingRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UUID createOrder(SessionGrant actor, UUID companyId, UUID planVersionId,
            String idempotencyDigest, String canonicalRequestDigest,
            long configuredLimitMinorUnits, Instant expiresAt) {
        bindCorrelation();
        return jdbc.queryForObject("""
            SELECT billing.create_order(?,?,?,?,?,?,?,?,?,?)
            """, UUID.class,
            actor.id(), actor.accountId(), companyId, actor.hostname(), planVersionId,
            idempotencyDigest, canonicalRequestDigest, configuredLimitMinorUnits,
            java.sql.Timestamp.from(expiresAt),
            com.saaserp.erp.platform.audit.application.CorrelationIdContext.current());
    }

    @Override
    public Optional<BillingOrder> getOrder(SessionGrant actor, UUID companyId, UUID orderId) {
        bindCorrelation();
        return jdbc.query("""
            SELECT * FROM billing.get_order(?,?,?,?,?)
            """, (rs, row) -> order(rs), actor.id(), actor.accountId(), companyId,
            actor.hostname(), orderId).stream().findFirst();
    }

    @Override
    public Page<BillingOrder> listCompanyOrders(
            SessionGrant actor, UUID companyId, int page, int size) {
        bindCorrelation();
        int offset = (page - 1) * size;
        List<ListedBillingOrder> listed = jdbc.query("""
            SELECT * FROM billing.list_company_orders(?,?,?,?,?,?)
            """, (rs, row) -> new ListedBillingOrder(listOrder(rs), rs.getLong("total_count")),
            actor.id(), actor.accountId(), companyId, actor.hostname(), size, offset);
        List<BillingOrder> items = listed.stream().map(ListedBillingOrder::order).toList();
        long total = listed.isEmpty() ? 0 : listed.getFirst().total();
        return new Page<>(items, page, size, total);
    }

    @Override
    public long cancelOrder(SessionGrant actor, UUID companyId, UUID orderId, long expectedVersion,
            String idempotencyDigest, String canonicalRequestDigest) {
        bindCorrelation();
        return retryRolledBackStatement(() -> jdbc.queryForObject("""
            SELECT billing.cancel_order(?,?,?,?,?,?,?,?,?)
            """, Long.class,
            actor.id(), actor.accountId(), companyId, actor.hostname(), orderId,
            expectedVersion, idempotencyDigest, canonicalRequestDigest,
            com.saaserp.erp.platform.audit.application.CorrelationIdContext.current()));
    }

    @Override
    public Reservation reserve(SessionGrant actor, UUID companyId, UUID orderId,
            String idempotencyDigest, String canonicalRequestDigest,
            String providerEnvironment, String providerOrderReference) {
        bindCorrelation();
        return jdbc.queryForObject("""
            SELECT * FROM billing.create_simulated_payment_attempt(?,?,?,?,?,?,?,?,?,?)
            """, (rs, row) -> new Reservation(new BillingPaymentAttempt(
                rs.getObject("attempt_id", UUID.class), orderId,
                rs.getInt("attempt_number"), "INTERNAL_SIMULATOR", providerEnvironment,
                rs.getString("provider_order_reference"),
                rs.getBigDecimal("amount"), rs.getString("currency"),
                PaymentAttemptState.valueOf(rs.getString("attempt_state")),
                rs.getLong("version"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("expires_at").toInstant()),
                rs.getBoolean("created_new")),
            actor.id(), actor.accountId(), companyId, actor.hostname(), orderId,
            idempotencyDigest, canonicalRequestDigest, providerEnvironment,
            providerOrderReference,
            com.saaserp.erp.platform.audit.application.CorrelationIdContext.current());
    }

    @Override
    public long finishCheckout(BillingPaymentAttempt attempt, String state, String outcome) {
        bindCorrelation();
        return retryRolledBackStatement(() -> jdbc.queryForObject("""
            SELECT billing.finish_simulated_checkout(?,?,?,?,?)
            """, Long.class, attempt.id(), attempt.version(), state, outcome,
            com.saaserp.erp.platform.audit.application.CorrelationIdContext.current()));
    }

    @Override
    public Optional<BillingPaymentAttempt> getAttempt(
            SessionGrant actor, UUID companyId, UUID orderId, UUID attemptId) {
        bindCorrelation();
        return jdbc.query("""
            SELECT * FROM billing.get_payment_attempt(?,?,?,?,?,?,?)
            """, (rs, row) -> new BillingPaymentAttempt(
                rs.getObject("attempt_id", UUID.class),
                rs.getObject("order_id", UUID.class),
                rs.getInt("attempt_number"), rs.getString("provider_code"),
                rs.getString("provider_environment"), rs.getString("provider_order_reference"),
                rs.getBigDecimal("amount"),
                rs.getString("currency"), PaymentAttemptState.valueOf(rs.getString("attempt_state")),
                rs.getLong("version"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("expires_at").toInstant()),
            actor.id(), actor.accountId(), companyId, actor.hostname(),
            orderId, attemptId,
            com.saaserp.erp.platform.audit.application.CorrelationIdContext.current())
            .stream().findFirst();
    }

    @Override
    public PaymentEventRepository.Receipt receive(String environment, VerifiedPaymentEvent event) {
        return jdbc.queryForObject("""
            SELECT * FROM billing.receive_simulated_payment_event(?,?,?,?,?,?,?,?,?,?,?)
            """, (rs, row) -> new PaymentEventRepository.Receipt(
                rs.getObject("receipt_id", UUID.class),
                rs.getBoolean("duplicate"), rs.getBoolean("conflict")),
            environment, event.eventId(), event.eventDigest(), event.payloadDigest(),
            event.keyId(), java.sql.Timestamp.from(event.issuedAt()),
            event.providerOrderReference(), event.providerTransactionReference(),
            event.amount(), event.currency(), event.state());
    }

    @Override
    public List<ClaimedEvent> claim(UUID workerId, int limit) {
        return jdbc.query("""
            SELECT * FROM billing.claim_simulated_payment_events(?,?)
            """, (rs, row) -> new ClaimedEvent(
                rs.getObject("receipt_id", UUID.class), rs.getString("event_id"),
                rs.getString("provider_environment"), rs.getString("provider_order_reference"),
                rs.getString("provider_transaction_reference"), rs.getBigDecimal("reported_amount"),
                rs.getString("reported_currency"), rs.getString("reported_state")),
            workerId, limit);
    }

    @Override
    public Completion complete(UUID receiptId, UUID workerId,
            PaymentGateway.RetrievalResult retrieval) {
        return jdbc.queryForObject("""
            SELECT * FROM billing.complete_simulated_payment_event(
                ?,?,?,?,?,?,?,?,?,?)
            """, (rs, row) -> new Completion(
                rs.getString("processing_state"), rs.getString("outcome_code"),
                rs.getString("attempt_state"), rs.getObject("transaction_id", UUID.class)),
            receiptId, workerId, retrieval.providerCode(), retrieval.environment(),
            retrieval.providerOrderReference(), retrieval.providerTransactionReference(),
            retrieval.amount(), retrieval.currency(), retrieval.state(),
            retrieval.evidenceDigest());
    }

    @Override public Reservation reserveHosted(SessionGrant actor, UUID orderId,
            String keyDigest,String requestDigest,String environment,String merchantId,String reference) {
        bindCorrelation();
        return jdbc.queryForObject("""
            SELECT * FROM billing.create_payhere_payment_attempt(?,?,?,?,?,?,?,?,?,?,?)
            """,(rs,row)->new Reservation(new BillingPaymentAttempt(
                rs.getObject("attempt_id",UUID.class),orderId,rs.getInt("attempt_number"),"PAYHERE",environment,
                rs.getString("provider_order_reference"),rs.getBigDecimal("amount"),rs.getString("currency"),
                PaymentAttemptState.valueOf(rs.getString("attempt_state")),rs.getLong("version"),
                rs.getTimestamp("created_at").toInstant(),rs.getTimestamp("expires_at").toInstant()),
                rs.getBoolean("created_new")),actor.id(),actor.accountId(),actor.companyId(),actor.hostname(),orderId,
            keyDigest,requestDigest,environment,reference,merchantId,
            com.saaserp.erp.platform.audit.application.CorrelationIdContext.current());
    }
    @Override public HostedPaymentRepository.Receipt receiveHosted(String environment,
            HostedPaymentProvider.Notification notification) {
        return retryRolledBackStatement(() -> jdbc.queryForObject("""
            SELECT * FROM billing.receive_payhere_notification(?,?,?,?,?,?,?,?,?,?)
            """,(rs,row)->new HostedPaymentRepository.Receipt(rs.getObject("receipt_id",UUID.class),
                rs.getBoolean("duplicate"),rs.getBoolean("conflict"),rs.getString("outcome_code")),
            environment,notification.merchantId(),notification.orderReference(),notification.amount(),
            notification.currency(),notification.providerStatus(),notification.signedDigest(),
            notification.paymentReferenceDigest(),notification.payloadDigest(),
            com.saaserp.erp.platform.audit.application.CorrelationIdContext.current()));
    }

    /** Retry only PostgreSQL-confirmed deadlocks: the entire function statement was rolled back. */
    static <T> T retryRolledBackStatement(java.util.function.Supplier<T> statement) {
        for (int attempt = 1; ; attempt++) {
            try {
                return statement.get();
            } catch (org.springframework.dao.DataAccessException failure) {
                boolean deadlock = false;
                for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                    if (cause instanceof SQLException sql && "40P01".equals(sql.getSQLState())) {
                        deadlock = true;
                        break;
                    }
                }
                // An enclosing transaction needs a whole-transaction retry by its owner.
                if (!deadlock || attempt >= 3
                        || org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
                    throw failure;
            }
        }
    }

    private void bindCorrelation() {
        jdbc.queryForObject("SELECT pg_catalog.set_config('hich.security.correlation_id',?,true)",
            String.class, com.saaserp.erp.platform.audit.application.CorrelationIdContext.current().toString());
    }

    private static BillingOrder order(ResultSet rs) throws SQLException {
        return new BillingOrder(
            rs.getObject("id", UUID.class),
            rs.getObject("account_id", UUID.class),
            rs.getObject("company_id", UUID.class),
            rs.getObject("plan_version_id", UUID.class),
            rs.getString("product_code"),
            rs.getString("plan_code"),
            rs.getString("plan_name"),
            rs.getBigDecimal("amount"),
            rs.getString("currency"),
            rs.getInt("subscription_term_seconds"),
            BillingOrderState.valueOf(rs.getString("state")),
            rs.getLong("version"),
            rs.getTimestamp("created_at").toInstant(),
            rs.getTimestamp("expires_at").toInstant());
    }

    private static BillingOrder listOrder(ResultSet rs) throws SQLException {
        return new BillingOrder(
            rs.getObject("id", UUID.class),
            rs.getObject("account_id", UUID.class),
            rs.getObject("company_id", UUID.class),
            rs.getObject("plan_version_id", UUID.class),
            rs.getString("product_code"),
            rs.getString("plan_code"),
            rs.getString("plan_name"),
            rs.getBigDecimal("amount"),
            rs.getString("currency"),
            rs.getInt("subscription_term_seconds"),
            BillingOrderState.valueOf(rs.getString("state")),
            rs.getLong("version"),
            rs.getTimestamp("created_at").toInstant(),
            rs.getTimestamp("expires_at").toInstant());
    }

    private record ListedBillingOrder(BillingOrder order, long total) { }
}
