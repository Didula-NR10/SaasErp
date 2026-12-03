package com.saaserp.erp.platform.billing;

import com.saaserp.erp.platform.billing.application.*;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;

/** Real restricted PostgreSQL calls. Hardware credentials/verified captures are trusted synthetic fixtures;
 * actual WebAuthn assertions and provider retrieval remain covered by their existing integration suites. */
@SpringBootTest
@ActiveProfiles("test")
class BillingAdministrationIntegrationTest {
    @Autowired BillingAdministrationRepository repository;
    @Autowired BillingAdministrationService service;
    @Autowired JdbcTemplate runtime;
    @Value("${app.datasource.migration.url}") String url;
    @Value("${app.datasource.migration.username}") String user;
    @Value("${app.datasource.migration.password}") String password;
    JdbcTemplate fixture;
    UUID company,order,payment,attempt,evidence;
    PlatformSessionContext requester,approver;
    String role;
    @BeforeEach void seed() {
        fixture=new JdbcTemplate(new DriverManagerDataSource(url,user,password));
        assertThat(fixture.queryForObject("SELECT current_database()",String.class)).isEqualTo("hich_erp_test");
        cleanupAbandonedFixtures();
        role="TEST_BILL_"+UUID.randomUUID().toString().replace("-","").substring(0,16).toUpperCase(Locale.ROOT);
        new TransactionTemplate(new DataSourceTransactionManager(fixture.getDataSource())).executeWithoutResult(tx->{
            fixture.queryForObject("SELECT set_config('hich.security.actor_id','00000000-0000-0000-0000-000000000000',true)",String.class);
            fixture.update("DELETE FROM platform.authorization_role_permissions WHERE role_code LIKE 'TEST_BILL_%' AND role_code NOT IN(SELECT role_code FROM platform.platform_account_roles)");
            fixture.update("DELETE FROM platform.authorization_roles WHERE code LIKE 'TEST_BILL_%' AND code NOT IN(SELECT role_code FROM platform.platform_account_roles)");
            fixture.update("INSERT INTO platform.authorization_roles(scope,code) VALUES('PLATFORM',?)",role);
            fixture.update("INSERT INTO platform.authorization_role_permissions(scope,role_code,permission_code) SELECT 'PLATFORM',?,code FROM platform.authorization_permissions WHERE code LIKE 'platform.billing.%'",role);
        });
        requester=admin();approver=admin();company=UUID.randomUUID();order=UUID.randomUUID();payment=UUID.randomUUID();attempt=UUID.randomUUID();evidence=UUID.randomUUID();
        fixture.update("INSERT INTO platform.auth_companies(id,hostname,status,entitled,mfa_required) VALUES(?,?,'ACTIVE',false,false)",company,"stage06-"+company+".example.test");
        fixture.update("""
            INSERT INTO billing.orders(id,account_id,company_id,product_id,plan_family_id,plan_version_id,product_code,plan_code,plan_name,
             amount,currency,subscription_term_seconds,feature_snapshot,state,expires_at)
            SELECT ?,?,?,p.id,f.id,v.id,p.code,f.code,f.display_name,100,'LKR',2592000,'[]'::jsonb,'PAYMENT_VERIFIED',clock_timestamp()+interval '15 minutes'
            FROM platform.catalog_products p JOIN platform.catalog_plan_families f ON f.product_id=p.id
            JOIN platform.catalog_plan_versions v ON v.plan_family_id=f.id WHERE p.code='mobile_shop' AND f.code='plus' AND v.version_number=1
            """,order,requester.accountId(),company);
        fixture.update("""
            INSERT INTO billing.payment_attempts(id,order_id,attempt_number,provider_code,provider_environment,provider_order_reference,amount,currency,state,expires_at,provider_merchant_id)
            VALUES(?,?,1,'PAYHERE','SANDBOX',?,100,'LKR','SUCCEEDED',clock_timestamp()+interval '15 minutes','1000000')
            """,attempt,order,"ph-"+order);
        fixture.update("INSERT INTO billing.payhere_retrieval_evidence(id,attempt_id,merchant_id,environment,outcome,records,evidence_digest) VALUES(?,?,'1000000','SANDBOX','FOUND','[]'::jsonb,?)",evidence,attempt,digest(evidence.toString()));
        fixture.update("""
            INSERT INTO billing.payment_transactions(id,order_id,attempt_id,provider_code,provider_environment,provider_transaction_reference,amount,currency,provider_state,verification_method,retrieval_evidence_id)
            VALUES(?,?,?,'PAYHERE','SANDBOX',?,100,'LKR','SUCCEEDED','PAYHERE_RETRIEVAL',?)
            """,payment,order,attempt,Long.toString(Math.abs(UUID.randomUUID().getMostSignificantBits())),evidence);
    }
    PlatformSessionContext admin() {
        UUID actor=UUID.randomUUID(),session=UUID.randomUUID();String binding=digest(session.toString()),credential=digest(actor.toString());
        fixture.update("INSERT INTO platform.accounts(id,normalized_email,password_hash,status,email_verified,email_verified_at,privileged,mfa_required) VALUES(?,?,?,'ACTIVE',true,clock_timestamp(),true,true)",actor,"stage06-"+actor+"@example.test","$argon2id$synthetic-not-a-login-hash");
        fixture.update("""
            INSERT INTO platform.platform_admin_credentials(id,account_id,credential_id_digest,credential_id,public_key_cose,attestation_evidence_digest,
             attestation_format,uv_verified,hardware_assured,attestation_object,attestation_client_data_json)
            VALUES(?,?,?,decode(?,'hex'),decode('01','hex'),?,'packed',true,true,decode('01','hex'),decode('01','hex'))
            """,UUID.randomUUID(),actor,credential,credential,credential);
        new TransactionTemplate(new DataSourceTransactionManager(fixture.getDataSource())).executeWithoutResult(tx->{
            fixture.queryForObject("SELECT set_config('hich.security.actor_id',?,true)",String.class,actor.toString());
            fixture.update("INSERT INTO platform.platform_account_roles(account_id,role_code,granted_by) VALUES(?,?,?)",actor,role,actor);
        });
        fixture.update("""
            INSERT INTO platform.platform_administrator_sessions(id,account_id,session_binding_digest,hostname,account_version,hardware_assurance,
             credential_id_digest,attestation_evidence_digest,attestation_verified_at,expires_at)
            VALUES(?,?,?,'admin.hich.com',1,'HARDWARE_ATTESTED',?,?,clock_timestamp()-interval '1 second',clock_timestamp()+interval '1 hour')
            """,session,actor,binding,credential,credential);
        return new PlatformSessionContext(session,actor,binding,"admin.hich.com");
    }
    UUID step(PlatformSessionContext actor,String permission,UUID target,Map<String,String> parameters) {
        String canonical=parameters.entrySet().stream().sorted(Map.Entry.comparingByKey()).map(e->e.getKey()+"="+e.getValue()).collect(java.util.stream.Collectors.joining("&"));
        UUID id=UUID.randomUUID();
        fixture.update("""
            INSERT INTO platform.platform_step_up_authorizations(id,platform_session_id,account_id,permission_code,target_type,target_id,details_digest,challenge_options,verified_at,expires_at)
            VALUES(?,?,?,?,'RESOURCE',?,?,'{}',clock_timestamp(),clock_timestamp()+interval '2 minutes')
            """,id,actor.sessionId(),actor.accountId(),permission,target.toString(),digest(canonical));return id;
    }
    Map<String,Object> command(PlatformSessionContext actor,String operation,UUID target,long version,String reason,UUID step,String key) {
        return repository.command(actor,operation,target,version,reason,step,digest(key));
    }
    Map<String,Object> request(String key) {
        UUID step=step(requester,"platform.billing.refund.request",payment,Map.of("amount","100.00","companyId",company.toString(),"currency","LKR","paymentId",payment.toString(),"reasonCode","CUSTOMER_REQUEST","version","1"));
        return command(requester,"REQUEST_REFUND",payment,1,"CUSTOMER_REQUEST",step,key);
    }
    UUID id(Map<String,Object> value){return UUID.fromString(value.get("id").toString());}
    UUID refundStep(PlatformSessionContext actor,String permission,Map<String,Object> refund,long version) {
        return step(actor,permission,id(refund),Map.of("operationDigest",refund.get("operationDigest").toString(),"version",Long.toString(version)));
    }
    void approve(Map<String,Object> refund) {
        command(approver,"APPROVE_REFUND",id(refund),1,null,refundStep(approver,"platform.billing.refund.approve",refund,1),"approve");
    }
    Map<String,Object> execute(Map<String,Object> refund,String key) {
        return command(approver,"EXECUTE_REFUND",id(refund),2,null,refundStep(approver,"platform.billing.refund.execute",refund,2),key);
    }
    @Test void platformPermissionsHostSessionRevocationAndPaginationAreEnforced() {
        assertThat(service.read(requester,"ORDERS",company,null,1,10).get("total").toString()).isEqualTo("1");
        assertThat(service.read(requester,"ORDERS",UUID.randomUUID(),null,1,10).get("total").toString()).isEqualTo("0");
        assertThat(service.read(requester,"SUBSCRIPTIONS",company,null,1,10).get("items")).isEqualTo(List.of());
        assertThatThrownBy(()->service.read(requester,"ORDERS",null,null,1,101)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->service.read(new PlatformSessionContext(requester.sessionId(),requester.accountId(),requester.sessionBindingDigest(),"company.hich.com"),"ORDERS",null,null,1,10)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        fixture.update("UPDATE platform.platform_administrator_sessions SET revoked_at=clock_timestamp() WHERE id=?",requester.sessionId());
        assertThatThrownBy(()->service.read(requester,"ORDERS",null,null,1,10)).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
    @Test void fullReservationReplayChangedDetailsAndImmutableTerms() {
        var refund=request("request");
        assertThat(command(requester,"REQUEST_REFUND",payment,1,"CUSTOMER_REQUEST",null,"request").get("replay")).isEqualTo(true);
        assertThatThrownBy(()->command(requester,"REQUEST_REFUND",payment,1,"SERVICE_UNAVAILABLE",null,"request")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(()->request("another")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(fixture.queryForObject("SELECT amount FROM billing.refund_requests WHERE id=?",BigDecimal.class,id(refund))).isEqualByComparingTo("100.00");
        assertThatThrownBy(()->fixture.update("UPDATE billing.refund_requests SET amount=1 WHERE id=?",id(refund))).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
    @Test void independentApprovalFreshBindingAndRequesterCannotExecute() {
        var refund=request("request");
        assertThatThrownBy(()->command(requester,"APPROVE_REFUND",id(refund),1,null,refundStep(requester,"platform.billing.refund.approve",refund,1),"self")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(()->command(approver,"APPROVE_REFUND",id(refund),1,null,step(approver,"platform.billing.refund.approve",id(refund),Map.of("operationDigest",digest("wrong"),"version","1")),"changed")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        approve(refund);
        assertThatThrownBy(()->command(requester,"EXECUTE_REFUND",id(refund),2,null,refundStep(requester,"platform.billing.refund.execute",refund,2),"self-execute")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        var claim=execute(refund,"execute");
        assertThat(repository.complete(UUID.fromString(claim.get("attemptId").toString()),UUID.fromString(claim.get("leaseToken").toString()),new PaymentRefund.Result("SUCCEEDED","61001"))).isEqualTo("SUCCEEDED");
        assertThat(repository.complete(UUID.fromString(claim.get("attemptId").toString()),UUID.fromString(claim.get("leaseToken").toString()),new PaymentRefund.Result("SUCCEEDED","61001"))).isEqualTo("STALE");
    }
    @Test void currentRequesterAndApproverAuthorizationAreRevalidated() {
        var refund=request("request");approve(refund);
        fixture.update("UPDATE platform.platform_administrator_sessions SET revoked_at=clock_timestamp() WHERE id=?",requester.sessionId());
        assertThatThrownBy(()->execute(refund,"execute")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        fixture.update("UPDATE platform.platform_administrator_sessions SET revoked_at=NULL WHERE id=?",requester.sessionId());
        fixture.update("UPDATE platform.platform_administrator_sessions SET revoked_at=clock_timestamp() WHERE id=?",approver.sessionId());
        assertThatThrownBy(()->execute(refund,"execute2")).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
    @Test void permissionWithdrawalAndMissingExecutionPermissionDenyEvenValidSessions() {
        var refund=request("request");approve(refund);
        new TransactionTemplate(new DataSourceTransactionManager(fixture.getDataSource())).executeWithoutResult(tx->{
            fixture.queryForObject("SELECT set_config('hich.security.actor_id',?,true)",String.class,requester.accountId().toString());
            fixture.update("DELETE FROM platform.authorization_role_permissions WHERE role_code=? AND permission_code='platform.billing.refund.execute'",role);
        });
        assertThatThrownBy(()->execute(refund,"no-execution-permission")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        new TransactionTemplate(new DataSourceTransactionManager(fixture.getDataSource())).executeWithoutResult(tx->{
            fixture.queryForObject("SELECT set_config('hich.security.actor_id',?,true)",String.class,requester.accountId().toString());
            fixture.update("INSERT INTO platform.authorization_role_permissions VALUES('PLATFORM',?,'platform.billing.refund.execute')",role);
            fixture.update("DELETE FROM platform.authorization_role_permissions WHERE role_code=? AND permission_code='platform.billing.refund.approve'",role);
        });
        assertThatThrownBy(()->execute(refund,"approval-permission-revoked")).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
    @Test void adverseRetrievedEvidencePreventsRefundButPreservesPaidPeriods() {
        UUID subscription=UUID.randomUUID();
        fixture.update("INSERT INTO billing.subscriptions(id,company_id,product_id,sequence) SELECT ?,company_id,product_id,1 FROM billing.orders WHERE id=?",subscription,order);
        fixture.update("""
            INSERT INTO billing.subscription_periods(subscription_id,company_id,product_id,order_id,transaction_id,plan_version_id,sequence,terms,state,valid_from,valid_until)
            SELECT ?,company_id,product_id,id,?,plan_version_id,1,COALESCE(entitlement_snapshot,'{"features":[]}'::jsonb),'ALLOCATED',statement_timestamp(),statement_timestamp()+interval '720 hours' FROM billing.orders WHERE id=?
            """,subscription,payment,order);
        var before=fixture.queryForMap("SELECT valid_from,valid_until,terms FROM billing.subscription_periods WHERE order_id=?",order);
        var refund=request("request");approve(refund);
        fixture.update("""
            INSERT INTO billing.payhere_retrieval_evidence(attempt_id,merchant_id,environment,outcome,records,evidence_digest)
            SELECT ?,'1000000','SANDBOX','FOUND',jsonb_build_array(jsonb_build_object('id',provider_transaction_reference,'status','CHARGEBACKED')),? FROM billing.payment_transactions WHERE id=?
            """,attempt,digest("chargeback"),payment);
        assertThatThrownBy(()->execute(refund,"conflicting")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(fixture.queryForMap("SELECT valid_from,valid_until,terms FROM billing.subscription_periods WHERE order_id=?",order)).isEqualTo(before);
        assertThat(fixture.queryForObject("SELECT state FROM billing.refund_requests WHERE id=?",String.class,id(refund))).isEqualTo("APPROVED");
    }
    @Test void changedVersionAndExpiredApprovalCannotExecute() {
        var refund=request("request");approve(refund);
        assertThatThrownBy(()->command(approver,"EXECUTE_REFUND",id(refund),1,null,refundStep(approver,"platform.billing.refund.execute",refund,1),"stale")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        // Approval expiry is separately bounded; age it through the database's immutable fixture-only clock seam.
        fixture.execute("ALTER TABLE billing.refund_requests DISABLE TRIGGER billing_refund_terms_immutable");
        try {fixture.update("UPDATE billing.refund_requests SET approval_expires_at=clock_timestamp()-interval '1 second' WHERE id=?",id(refund));}
        finally {fixture.execute("ALTER TABLE billing.refund_requests ENABLE TRIGGER billing_refund_terms_immutable");}
        assertThatThrownBy(()->execute(refund,"expired")).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
    @Test void uncertainOutcomeAndExpiredLeaseRetainReservationWithoutResubmission() {
        var refund=request("request");approve(refund);var claim=execute(refund,"execute");
        UUID attemptId=UUID.fromString(claim.get("attemptId").toString()),token=UUID.fromString(claim.get("leaseToken").toString());
        assertThat(repository.complete(attemptId,UUID.randomUUID(),new PaymentRefund.Result("SUCCEEDED","61002"))).isEqualTo("STALE");
        fixture.update("UPDATE billing.refund_execution_attempts SET lease_until=clock_timestamp()-interval '1 second' WHERE id=?",attemptId);
        assertThat(repository.recover()).isGreaterThanOrEqualTo(1);
        assertThat(fixture.queryForObject("SELECT state FROM billing.refund_requests WHERE id=?",String.class,id(refund))).isEqualTo("UNKNOWN");
        assertThat(repository.complete(attemptId,token,new PaymentRefund.Result("SUCCEEDED","61002"))).isEqualTo("STALE");
        assertThatThrownBy(()->request("another")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(()->execute(refund,"retry")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(fixture.queryForObject("SELECT count(*) FROM billing.refund_execution_attempts WHERE refund_id=?",Integer.class,id(refund))).isEqualTo(1);
    }
    @Test void concurrentRequestsAndExecutorsHaveOneFinancialOutcome() throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            var calls=pool.<Map<String,Object>>invokeAll(List.of(()->request("concurrent"),()->request("concurrent")));
            var refund=calls.get(0).get();assertThat(id(calls.get(1).get())).isEqualTo(id(refund));approve(refund);
            UUID one=refundStep(approver,"platform.billing.refund.execute",refund,2),two=refundStep(approver,"platform.billing.refund.execute",refund,2);
            var executions=pool.<Map<String,Object>>invokeAll(List.of(()->command(approver,"EXECUTE_REFUND",id(refund),2,null,one,"same-execute"),()->command(approver,"EXECUTE_REFUND",id(refund),2,null,two,"same-execute")));
            assertThat(executions.get(0).get().get("attemptId")).isEqualTo(executions.get(1).get().get("attemptId"));
            assertThat(fixture.queryForObject("SELECT count(*) FROM billing.refund_execution_attempts WHERE refund_id=?",Integer.class,id(refund))).isEqualTo(1);
        } finally {pool.shutdownNow();}
    }
    @Test void realExecutionIsBlockedAndPublicResultHasNoInternalLeaseOrProviderIdentity() {
        var refund=request("request");approve(refund);
        var result=service.command(approver,"EXECUTE_REFUND",id(refund),2,null,refundStep(approver,"platform.billing.refund.execute",refund,2),"blocked-execution-key");
        assertThat(result.get("state")).isEqualTo("BLOCKED");assertThat(result).doesNotContainKeys("leaseToken","paymentReference","merchantId");
        assertThat(fixture.queryForObject("SELECT state FROM billing.refund_requests WHERE id=?",String.class,id(refund))).isEqualTo("APPROVED");
        assertThat(service.read(approver,"REFUNDS",company,null,1,10).toString()).doesNotContain("requester_binding","lease_token","$argon2id$synthetic-not-a-login-hash");
    }
    @Test void investigationUsesExistingReconciliationAndNeverConfirmsMoney() {
        var opened=command(requester,"OPEN_CASE",order,1,"PAYMENT_DISCREPANCY",null,"case");UUID caseId=id(opened);
        command(requester,"ASSIGN_CASE",caseId,1,null,null,"assign");
        command(requester,"RECONCILE",caseId,2,null,null,"reconcile");
        assertThat(fixture.queryForObject("SELECT state FROM billing.payhere_reconciliation_jobs WHERE attempt_id=?",String.class,attempt)).isEqualTo("READY");
        assertThat(service.read(requester,"CASES",company,null,1,10).toString()).contains("reconciliation","evidence");
        assertThatThrownBy(()->command(requester,"RESOLVE_CASE",caseId,3,"MARK_PAID",null,"illegal")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        UUID step=step(requester,"platform.billing.reconcile.resolve",caseId,Map.of("resolution","NO_FINANCIAL_CHANGE","version","3"));
        assertThat(command(requester,"RESOLVE_CASE",caseId,3,"NO_FINANCIAL_CHANGE",step,"resolve").get("state")).isEqualTo("RESOLVED");
        assertThat(fixture.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Integer.class,order)).isEqualTo(1);
    }
    @Test void caseCannotResolveWithoutIndependentOwnedEvidence() {
        // Trusted fixture preparation models an unpaid order; production immutability is unchanged.
        new TransactionTemplate(new DataSourceTransactionManager(fixture.getDataSource())).executeWithoutResult(tx->{
            fixture.execute("ALTER TABLE billing.payment_transactions DISABLE TRIGGER billing_payment_transactions_immutable");
            fixture.execute("ALTER TABLE billing.payhere_retrieval_evidence DISABLE TRIGGER billing_payhere_retrieval_immutable");
            fixture.update("DELETE FROM billing.payment_transactions WHERE order_id=?",order);
            fixture.update("DELETE FROM billing.payhere_retrieval_evidence WHERE attempt_id=?",attempt);
            fixture.execute("ALTER TABLE billing.payment_transactions ENABLE TRIGGER billing_payment_transactions_immutable");
            fixture.execute("ALTER TABLE billing.payhere_retrieval_evidence ENABLE TRIGGER billing_payhere_retrieval_immutable");
        });
        var opened=command(requester,"OPEN_CASE",order,1,"PAYMENT_DISCREPANCY",null,"case-no-evidence");UUID caseId=id(opened);
        UUID step=step(requester,"platform.billing.reconcile.resolve",caseId,Map.of("resolution","NO_FINANCIAL_CHANGE","version","1"));
        assertThatThrownBy(()->command(requester,"RESOLVE_CASE",caseId,1,"NO_FINANCIAL_CHANGE",step,"resolve-no-evidence")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(fixture.queryForObject("SELECT state FROM billing.investigation_cases WHERE id=?",String.class,caseId)).isEqualTo("OPEN");
        assertThat(fixture.queryForObject("SELECT consumed_at IS NULL FROM platform.platform_step_up_authorizations WHERE id=?",Boolean.class,step)).isTrue();
    }
    @Test void auditFailureRollsBackReservationAndStepConsumptionThenRecovers() {
        fixture.execute("CREATE FUNCTION billing.stage06_fail_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'synthetic audit failure'; END; $$");
        fixture.execute("CREATE TRIGGER stage06_audit_failure BEFORE INSERT ON billing.administration_evidence FOR EACH ROW EXECUTE FUNCTION billing.stage06_fail_audit()");
        try {assertThatThrownBy(()->request("rollback")).isInstanceOf(org.springframework.dao.DataAccessException.class);}
        finally {fixture.execute("DROP TRIGGER stage06_audit_failure ON billing.administration_evidence");fixture.execute("DROP FUNCTION billing.stage06_fail_audit()");}
        assertThat(fixture.queryForObject("SELECT count(*) FROM billing.refund_requests WHERE order_id=?",Integer.class,order)).isZero();
        assertThat(fixture.queryForObject("SELECT count(*) FROM platform.platform_step_up_authorizations WHERE account_id=? AND consumed_at IS NOT NULL",Integer.class,requester.accountId())).isZero();
        assertThat(request("rollback").get("state")).isEqualTo("REQUESTED");
        assertThatThrownBy(()->fixture.update("UPDATE billing.administration_evidence SET reason='changed' WHERE order_id=?",order)).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
    @Test void completionAuditFailureRollsBackThenRecoversWithoutAnotherSubmission() {
        var refund=request("request");approve(refund);var claim=execute(refund,"execute");
        UUID attemptId=UUID.fromString(claim.get("attemptId").toString()),token=UUID.fromString(claim.get("leaseToken").toString());
        fixture.execute("CREATE FUNCTION billing.stage06_fail_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'synthetic audit failure'; END; $$");
        fixture.execute("CREATE TRIGGER stage06_audit_failure BEFORE INSERT ON billing.administration_evidence FOR EACH ROW EXECUTE FUNCTION billing.stage06_fail_audit()");
        try {assertThatThrownBy(()->repository.complete(attemptId,token,new PaymentRefund.Result("SUCCEEDED","61003"))).isInstanceOf(org.springframework.dao.DataAccessException.class);}
        finally {fixture.execute("DROP TRIGGER stage06_audit_failure ON billing.administration_evidence");fixture.execute("DROP FUNCTION billing.stage06_fail_audit()");}
        assertThat(fixture.queryForObject("SELECT state FROM billing.refund_requests WHERE id=?",String.class,id(refund))).isEqualTo("SUBMITTED");
        assertThat(fixture.queryForObject("SELECT count(*) FROM billing.refund_provider_observations WHERE attempt_id=?",Integer.class,attemptId)).isZero();
        assertThat(repository.complete(attemptId,token,new PaymentRefund.Result("SUCCEEDED","61003"))).isEqualTo("SUCCEEDED");
        assertThat(fixture.queryForObject("SELECT state FROM billing.orders WHERE id=?",String.class,order)).isEqualTo("PAYMENT_REVIEW");
        assertThat(fixture.queryForObject("SELECT provider_refund_reference FROM billing.refund_provider_observations WHERE attempt_id=?",String.class,attemptId)).isEqualTo("61003");
    }
    @Test void stage07ConfirmedRefundPreservesCommittedPeriodAndCurrentPaidAuthority() {
        stage07AssertRefundPreservesPeriod("SUCCEEDED");
    }
    @Test void stage07UnknownRefundRecoveryPreservesPaidAuthorityAndNeverResubmits() {
        stage07AssertRefundPreservesPeriod("UNKNOWN");
    }
    private void stage07AssertRefundPreservesPeriod(String outcome) {
        // Trusted immutable paid-period fixture; actual allocation/readiness is exercised through HTTP separately.
        UUID subscription=UUID.randomUUID();
        fixture.update("INSERT INTO billing.subscriptions(id,company_id,product_id,sequence) SELECT ?,company_id,product_id,1 FROM billing.orders WHERE id=?",subscription,order);
        fixture.update("""
            INSERT INTO billing.subscription_periods(subscription_id,company_id,product_id,order_id,transaction_id,plan_version_id,sequence,terms,state,valid_from,valid_until)
            SELECT ?,company_id,product_id,id,?,plan_version_id,1,COALESCE(entitlement_snapshot,'{"features":[]}'::jsonb),'ALLOCATED',statement_timestamp(),statement_timestamp()+interval '720 hours' FROM billing.orders WHERE id=?
            """,subscription,payment,order);
        var before=fixture.queryForMap("SELECT id,terms,valid_from,valid_until FROM billing.subscription_periods WHERE order_id=?",order);
        var refund=request("stage07-request");approve(refund);int[] calls={0};
        PaymentRefund controlled=new PaymentRefund(){
            public boolean executionEnabled(){return true;}
            public Result refund(Command command){calls[0]++;assertThat(command.amount()).isEqualByComparingTo("100.00");
                assertThat(command.merchantId()).isEqualTo("1000000");return new Result(outcome,"SUCCEEDED".equals(outcome)?"67001":null);}
        };
        var workflow=new BillingAdministrationService(repository,controlled);
        UUID step=refundStep(approver,"platform.billing.refund.execute",refund,2);
        assertThat(workflow.command(approver,"EXECUTE_REFUND",id(refund),2,null,step,"stage07-execution-key").get("state")).isEqualTo(outcome);
        workflow.command(approver,"EXECUTE_REFUND",id(refund),2,null,step,"stage07-execution-key");
        assertThat(calls[0]).isEqualTo(1);
        assertThat(fixture.queryForMap("SELECT id,terms,valid_from,valid_until FROM billing.subscription_periods WHERE order_id=?",order)).isEqualTo(before);
        assertThat(fixture.queryForObject("SELECT platform.company_has_paid_access(?)",Boolean.class,company)).isTrue();
        assertThat(fixture.queryForObject("SELECT state FROM billing.orders WHERE id=?",String.class,order)).isEqualTo("PAYMENT_REVIEW");
        assertThat(fixture.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Integer.class,order)).isEqualTo(1);
        assertThat(fixture.queryForObject("SELECT count(*) FROM billing.administration_evidence WHERE order_id=? AND operation='REFUND_RESULT'",Integer.class,order)).isEqualTo(1);
    }
    @Test void runtimeCannotEditFinancialTablesOrUseInternalHelpers() {
        assertThat(fixture.queryForObject("SELECT checksum FROM billing.flyway_schema_history WHERE version='15' AND success",Integer.class)).isEqualTo(-2118006103);
        assertThat(fixture.queryForObject("SELECT count(*) FROM platform.authorization_role_permissions WHERE permission_code IN ('platform.billing.orders.read','platform.billing.subscriptions.read','platform.billing.reconcile.read','platform.billing.reconcile','platform.billing.reconcile.resolve','platform.billing.refund.request','platform.billing.refund.approve','platform.billing.refund.execute','platform.billing.audit.read') AND role_code NOT LIKE 'TEST_BILL_%' ",Integer.class)).isZero();
        for(String table:List.of("refund_requests","refund_execution_attempts","refund_provider_observations","case_resolution_evidence","administration_evidence","administration_commands","investigation_cases"))
            assertThat(runtime.queryForObject("SELECT has_table_privilege(current_user,?,'INSERT,UPDATE,DELETE')",Boolean.class,"billing."+table)).isFalse();
        assertThat(runtime.queryForObject("SELECT has_function_privilege(current_user,'billing.apply_admin_billing_command(uuid,uuid,text,text,text,uuid,bigint,text,uuid,text,uuid)','EXECUTE')",Boolean.class)).isFalse();
        assertThatThrownBy(()->command(requester,"REQUEST_REFUND",UUID.randomUUID(),1,"CUSTOMER_REQUEST",null,"foreign")).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
    @AfterEach void cleanup() {
        if(fixture==null||requester==null||approver==null)return;
        new TransactionTemplate(new DataSourceTransactionManager(fixture.getDataSource())).executeWithoutResult(tx->{
            fixture.queryForObject("SELECT set_config('hich.security.actor_id','00000000-0000-0000-0000-000000000000',true)",String.class);
            for(String[] item:new String[][]{{"case_resolution_evidence","billing_case_resolution_evidence_immutable"},{"refund_provider_observations","billing_refund_observation_immutable"},{"administration_commands","billing_administration_commands_immutable"},{"administration_evidence","billing_administration_evidence_immutable"},{"refund_requests","billing_refund_terms_immutable"},{"payment_transactions","billing_payment_transactions_immutable"},{"payhere_retrieval_evidence","billing_payhere_retrieval_immutable"}})
                fixture.execute("ALTER TABLE billing."+item[0]+" DISABLE TRIGGER "+item[1]);
            fixture.update("DELETE FROM billing.administration_commands WHERE actor_id IN (?,?)",requester.accountId(),approver.accountId());
            fixture.update("DELETE FROM billing.administration_evidence WHERE actor_id IN (?,?)",requester.accountId(),approver.accountId());
            fixture.update("DELETE FROM billing.refund_provider_observations WHERE attempt_id IN(SELECT a.id FROM billing.refund_execution_attempts a JOIN billing.refund_requests r ON r.id=a.refund_id WHERE r.order_id=?)",order);
            fixture.update("DELETE FROM billing.refund_execution_attempts WHERE refund_id IN(SELECT id FROM billing.refund_requests WHERE order_id=?)",order);
            fixture.update("DELETE FROM billing.refund_requests WHERE order_id=?",order);
            fixture.update("DELETE FROM billing.case_resolution_evidence WHERE order_id=?",order);
            fixture.update("DELETE FROM billing.investigation_cases WHERE order_id=?",order);
            fixture.execute("ALTER TABLE billing.subscription_periods DISABLE TRIGGER billing_paid_period_immutable");
            fixture.update("DELETE FROM billing.subscription_periods WHERE order_id=?",order);
            fixture.execute("ALTER TABLE billing.subscription_periods ENABLE TRIGGER billing_paid_period_immutable");
            fixture.update("DELETE FROM billing.subscriptions WHERE company_id=?",company);
            fixture.update("DELETE FROM billing.payment_transactions WHERE order_id=?",order);
            fixture.update("DELETE FROM billing.payhere_retrieval_evidence WHERE attempt_id=?",attempt);
            fixture.update("DELETE FROM billing.payment_attempts WHERE order_id=?",order);
            fixture.update("DELETE FROM billing.orders WHERE id=?",order);
            for(String[] item:new String[][]{{"case_resolution_evidence","billing_case_resolution_evidence_immutable"},{"refund_provider_observations","billing_refund_observation_immutable"},{"administration_commands","billing_administration_commands_immutable"},{"administration_evidence","billing_administration_evidence_immutable"},{"refund_requests","billing_refund_terms_immutable"},{"payment_transactions","billing_payment_transactions_immutable"},{"payhere_retrieval_evidence","billing_payhere_retrieval_immutable"}})
                fixture.execute("ALTER TABLE billing."+item[0]+" ENABLE TRIGGER "+item[1]);
            for(PlatformSessionContext actor:List.of(requester,approver)) {
                fixture.update("DELETE FROM platform.platform_step_up_authorizations WHERE account_id=?",actor.accountId());
                fixture.update("DELETE FROM platform.platform_administrator_sessions WHERE account_id=?",actor.accountId());
                fixture.update("DELETE FROM platform.platform_admin_credentials WHERE account_id=?",actor.accountId());
                fixture.update("DELETE FROM platform.platform_account_roles WHERE account_id=?",actor.accountId());
                fixture.update("DELETE FROM platform.accounts WHERE id=?",actor.accountId());
            }
            fixture.update("DELETE FROM platform.auth_companies WHERE id=?",company);
            fixture.update("DELETE FROM platform.authorization_role_permissions WHERE role_code=?",role);
            fixture.update("DELETE FROM platform.authorization_roles WHERE code=?",role);
        });
    }
    private void cleanupAbandonedFixtures() {
        // Only this suite's named synthetic namespace is reclaimed after a failed owner-fixture cleanup.
        var abandoned=fixture.query("SELECT id FROM platform.accounts WHERE normalized_email ~ '^stage06-[a-f0-9-]{36}@example[.]test$'",(rs,n)->rs.getObject(1,UUID.class));
        if(abandoned.isEmpty())return;
        String ids=abandoned.stream().map(id->"'"+id+"'::uuid").collect(java.util.stream.Collectors.joining(","));
        String orders="SELECT id FROM billing.orders WHERE account_id IN ("+ids+")";
        var companies=fixture.query("SELECT DISTINCT company_id FROM billing.orders WHERE account_id IN ("+ids+")",(rs,n)->rs.getObject(1,UUID.class));
        new TransactionTemplate(new DataSourceTransactionManager(fixture.getDataSource())).executeWithoutResult(tx->{
            fixture.queryForObject("SELECT set_config('hich.security.actor_id','00000000-0000-0000-0000-000000000000',true)",String.class);
            String[][] triggers={{"case_resolution_evidence","billing_case_resolution_evidence_immutable"},{"refund_provider_observations","billing_refund_observation_immutable"},{"administration_commands","billing_administration_commands_immutable"},{"administration_evidence","billing_administration_evidence_immutable"},{"refund_requests","billing_refund_terms_immutable"},{"payment_transactions","billing_payment_transactions_immutable"},{"payhere_retrieval_evidence","billing_payhere_retrieval_immutable"},{"subscription_periods","billing_paid_period_immutable"}};
            for(String[] item:triggers)fixture.execute("ALTER TABLE billing."+item[0]+" DISABLE TRIGGER "+item[1]);
            fixture.execute("DELETE FROM billing.administration_commands WHERE actor_id IN ("+ids+")");
            fixture.execute("DELETE FROM billing.administration_evidence WHERE actor_id IN ("+ids+")");
            String refunds="SELECT id FROM billing.refund_requests WHERE order_id IN ("+orders+")";
            fixture.execute("DELETE FROM billing.refund_provider_observations WHERE attempt_id IN(SELECT id FROM billing.refund_execution_attempts WHERE refund_id IN("+refunds+"))");
            fixture.execute("DELETE FROM billing.refund_execution_attempts WHERE refund_id IN("+refunds+")");
            fixture.execute("DELETE FROM billing.refund_requests WHERE order_id IN("+orders+")");
            fixture.execute("DELETE FROM billing.case_resolution_evidence WHERE order_id IN("+orders+")");
            fixture.execute("DELETE FROM billing.investigation_cases WHERE order_id IN("+orders+")");
            fixture.execute("DELETE FROM billing.subscription_periods WHERE order_id IN("+orders+")");
            for(UUID company:companies)fixture.update("DELETE FROM billing.subscriptions WHERE company_id=?",company);
            fixture.execute("DELETE FROM billing.payment_transactions WHERE order_id IN("+orders+")");
            fixture.execute("DELETE FROM billing.payhere_retrieval_evidence WHERE attempt_id IN(SELECT id FROM billing.payment_attempts WHERE order_id IN("+orders+"))");
            fixture.execute("DELETE FROM billing.payment_attempts WHERE order_id IN("+orders+")");
            fixture.execute("DELETE FROM billing.orders WHERE account_id IN("+ids+")");
            for(String[] item:triggers)fixture.execute("ALTER TABLE billing."+item[0]+" ENABLE TRIGGER "+item[1]);
            for(String table:List.of("platform_step_up_authorizations","platform_administrator_sessions","platform_admin_credentials","platform_account_roles"))
                fixture.execute("DELETE FROM platform."+table+" WHERE account_id IN("+ids+")");
            fixture.execute("DELETE FROM platform.accounts WHERE id IN("+ids+")");
            for(UUID company:companies)fixture.update("DELETE FROM platform.auth_companies WHERE id=?",company);
        });
    }
    static String digest(String input) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8)));}
        catch(Exception e){throw new IllegalStateException(e);}
    }
}
