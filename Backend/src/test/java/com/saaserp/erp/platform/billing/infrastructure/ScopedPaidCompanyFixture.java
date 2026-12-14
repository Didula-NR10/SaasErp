package com.saaserp.erp.platform.billing.infrastructure;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Explicit synthetic verified purchase for security tests; never derives a grant from entitled=true. */
public final class ScopedPaidCompanyFixture implements AutoCloseable {
    private final JdbcTemplate jdbc;
    private final UUID order=UUID.randomUUID(),attempt=UUID.randomUUID(),evidence=UUID.randomUUID(),transaction=UUID.randomUUID();
    private UUID subscription,event,token;
    private final boolean ownsSubscription;
    public ScopedPaidCompanyFixture(JdbcTemplate jdbc,UUID account,UUID company) {
        this(jdbc,account,company,true);
    }
    public ScopedPaidCompanyFixture(JdbcTemplate jdbc,UUID account,UUID company,boolean activate) {
        this(jdbc,account,company,activate,"mobile_shop");
    }
    public ScopedPaidCompanyFixture(JdbcTemplate jdbc,UUID account,UUID company,boolean activate,String product) {
        this(jdbc,account,company,activate,product,true);
    }
    public ScopedPaidCompanyFixture(JdbcTemplate jdbc,UUID account,UUID company,boolean activate,String product,boolean claim) {
        this(jdbc,account,company,activate,product,claim,true);
    }
    public ScopedPaidCompanyFixture(JdbcTemplate jdbc,UUID account,UUID company,boolean activate,String product,boolean claim,boolean ownsSubscription) {
        if(!ownsSubscription && (activate||claim))throw new IllegalArgumentException("Renewal fixture must reuse the accepted event");
        this.ownsSubscription=ownsSubscription;
        if(activate && !claim)throw new IllegalArgumentException("Activation needs a claimed fixture");
        if(!java.util.List.of("mobile_shop","salon").contains(product))throw new IllegalArgumentException("Unsupported synthetic product");
        this.jdbc=jdbc;
        if(!"hich_erp_test".equals(jdbc.queryForObject("SELECT current_database()",String.class))
            ||!"hich_migrator_test".equals(jdbc.queryForObject("SELECT current_user",String.class)))
            throw new IllegalStateException("Synthetic paid fixtures require the restricted test migrator");
        jdbc.update("""
            INSERT INTO billing.orders(id,account_id,company_id,product_id,plan_family_id,plan_version_id,
                product_code,plan_code,plan_name,amount,currency,subscription_term_seconds,feature_snapshot,entitlement_snapshot,expires_at)
            SELECT ?,?,?,p.id,f.id,v.id,p.code,f.code,'Synthetic security-test purchase',123.45,'LKR',2592000,'[]',
                '{"employeeUnlimited":true,"storageUnlimited":true,"supportTier":"synthetic-security-test","features":[]}'::jsonb,
                clock_timestamp()+interval '1 hour'
            FROM platform.catalog_products p JOIN platform.catalog_plan_families f ON f.product_id=p.id
            JOIN platform.catalog_plan_versions v ON v.plan_family_id=f.id
            WHERE p.code=? AND v.state='PUBLISHED'
            ORDER BY f.code,v.version_number LIMIT 1
            """,order,account,company,product);
        jdbc.update("""
            INSERT INTO billing.payment_attempts(id,order_id,attempt_number,provider_code,provider_environment,provider_merchant_id,
                provider_order_reference,amount,currency,state,version,expires_at)
            VALUES(?,?,1,'PAYHERE','SANDBOX','1000000',?,123.45,'LKR','SUCCEEDED',1,clock_timestamp()+interval '30 minutes')
            """,attempt,order,"ph-"+attempt);
        jdbc.update("INSERT INTO billing.payhere_retrieval_evidence(id,attempt_id,merchant_id,environment,outcome,records,evidence_digest) VALUES(?,?,'1000000','SANDBOX','FOUND',jsonb_build_array(jsonb_build_object('id',?::text,'orderReference',?::text,'amount',123.45,'currency','LKR','status','RECEIVED')),?)",
            evidence,attempt,Long.toUnsignedString(transaction.getMostSignificantBits()),"ph-"+attempt,"0".repeat(64));
        jdbc.update("""
            INSERT INTO billing.payment_transactions(id,order_id,attempt_id,provider_code,provider_environment,
                provider_transaction_reference,amount,currency,provider_state,verification_method,retrieval_evidence_id)
            VALUES(?,?,?,'PAYHERE','SANDBOX',?,123.45,'LKR','SUCCEEDED','PAYHERE_RETRIEVAL',?)
            """,transaction,order,attempt,Long.toUnsignedString(transaction.getMostSignificantBits()),evidence);
        jdbc.update("UPDATE billing.orders SET state='PAYMENT_VERIFIED',version=version+1 WHERE id=?",order);
        subscription=jdbc.queryForObject("SELECT subscription_id FROM billing.subscription_periods WHERE order_id=?",UUID.class,order);
        event=jdbc.queryForObject("SELECT id FROM billing.provisioning_outbox WHERE subscription_id=?",UUID.class,subscription);
        if(claim)token=jdbc.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,event);
        if(activate) {
            jdbc.queryForObject("SELECT billing.record_provisioning_readiness(?,?,true,?,lpad(?,64,'0'),lpad(?,64,'0'),?)",
                String.class,event,token,UUID.randomUUID(),"a","b",UUID.randomUUID());
            jdbc.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID());
        }
    }
    public UUID order(){return order;}
    public UUID subscription(){return subscription;}
    public UUID event(){return event;}
    public UUID token(){return token;}
    @Override public void close() {
        new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource())).executeWithoutResult(tx->{
            jdbc.execute("ALTER TABLE billing.subscription_periods DISABLE TRIGGER billing_paid_period_immutable");
            jdbc.execute("ALTER TABLE billing.payment_transactions DISABLE TRIGGER billing_payment_transactions_immutable");
            jdbc.execute("ALTER TABLE billing.payhere_retrieval_evidence DISABLE TRIGGER billing_payhere_retrieval_immutable");
            jdbc.execute("ALTER TABLE billing.provisioning_readiness_evidence DISABLE TRIGGER billing_readiness_evidence_immutable");
            try {
                jdbc.update("DELETE FROM billing.financial_audit_details WHERE order_id=?",order);
                if(ownsSubscription){jdbc.update("DELETE FROM billing.provisioning_readiness_evidence WHERE subscription_id=?",subscription);
                jdbc.update("DELETE FROM billing.provisioning_outbox WHERE subscription_id=?",subscription);}
                jdbc.update("DELETE FROM billing.subscription_periods WHERE order_id=?",order);
                if(ownsSubscription)jdbc.update("DELETE FROM billing.subscriptions WHERE id=?",subscription);
                jdbc.update("DELETE FROM billing.payment_transactions WHERE id=?",transaction);
                jdbc.update("DELETE FROM billing.payhere_retrieval_evidence WHERE id=?",evidence);
                jdbc.update("DELETE FROM billing.payment_attempts WHERE id=?",attempt);
                jdbc.update("DELETE FROM billing.orders WHERE id=?",order);
            } finally {
                jdbc.execute("ALTER TABLE billing.subscription_periods ENABLE TRIGGER billing_paid_period_immutable");
                jdbc.execute("ALTER TABLE billing.payment_transactions ENABLE TRIGGER billing_payment_transactions_immutable");
                jdbc.execute("ALTER TABLE billing.payhere_retrieval_evidence ENABLE TRIGGER billing_payhere_retrieval_immutable");
                jdbc.execute("ALTER TABLE billing.provisioning_readiness_evidence ENABLE TRIGGER billing_readiness_evidence_immutable");
            }
        });
    }
}
