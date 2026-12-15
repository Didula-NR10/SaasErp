package com.saaserp.erp.platform.billing.infrastructure;

import java.sql.DriverManager;
import java.sql.Connection;
import java.sql.SQLException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.flywaydb.core.Flyway;
import com.saaserp.erp.config.LegacyReadinessUpgrade;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Stage02eReadinessPostgresTest {
    private JdbcTemplate jdbc;
    private UUID account;
    private UUID company;
    private ScopedPaidCompanyFixture fixture;
    private boolean restoreProvisioning;
    private boolean restoreSalonProvisioning;
    private UUID planVersion;
    private String restorePlanState;
    private final List<String> upgradeFixtures=new ArrayList<>();
    private String upgradePrefix;
    private String fixtureV27Sql;
    private Map<String,Object> originalPaidData;
    private Map<String,Object> originalAcknowledgement;
    private List<Map<String,Object>> originalCanonicalHistory;

    @BeforeEach
    void seed() {
        jdbc=new JdbcTemplate(new DriverManagerDataSource(
            "jdbc:postgresql://"+required("TEST_DB_HOST")+":"+required("TEST_DB_PORT")+"/hich_erp_test",
            required("TEST_DB_MIGRATION_USER"),required("TEST_DB_MIGRATION_PASSWORD")));
        assertThat(jdbc.queryForObject("SELECT current_database()",String.class)).isEqualTo("hich_erp_test");
        assertThat(jdbc.queryForObject("SELECT current_user",String.class)).isEqualTo("hich_migrator_test");
        restoreProvisioning=jdbc.queryForObject(
            "SELECT provisioning_supported FROM platform.catalog_products WHERE code='mobile_shop'",
            Boolean.class);
        restoreSalonProvisioning=jdbc.queryForObject(
            "SELECT provisioning_supported FROM platform.catalog_products WHERE code='salon'",
            Boolean.class);
        jdbc.execute("ALTER TABLE platform.catalog_products DISABLE TRIGGER catalog_products_controlled_mutation");
        try {
            jdbc.update("UPDATE platform.catalog_products SET provisioning_supported=true WHERE code='mobile_shop'");
            jdbc.update("UPDATE platform.catalog_products SET provisioning_supported=true WHERE code='salon'");
        } finally {
            jdbc.execute("ALTER TABLE platform.catalog_products ENABLE TRIGGER catalog_products_controlled_mutation");
        }
        planVersion=jdbc.queryForObject("""
            SELECT v.id FROM platform.catalog_plan_versions v
            JOIN platform.catalog_plan_families f ON f.id=v.plan_family_id
            JOIN platform.catalog_products p ON p.id=f.product_id
            WHERE p.code='mobile_shop' AND f.code='plus'
            ORDER BY v.version_number DESC LIMIT 1
            """,UUID.class);
        restorePlanState=jdbc.queryForObject("SELECT state FROM platform.catalog_plan_versions WHERE id=?",String.class,planVersion);
        jdbc.execute("ALTER TABLE platform.catalog_plan_versions DISABLE TRIGGER catalog_plan_versions_immutable");
        try {
            jdbc.update("UPDATE platform.catalog_plan_versions SET state='PUBLISHED',published_at=clock_timestamp(),retired_at=NULL WHERE id=?",planVersion);
        } finally {
            jdbc.execute("ALTER TABLE platform.catalog_plan_versions ENABLE TRIGGER catalog_plan_versions_immutable");
        }
        account=UUID.randomUUID();
        company=UUID.randomUUID();
        jdbc.update("""
            INSERT INTO platform.accounts(id,normalized_email,password_hash,status,email_verified,email_verified_at,privileged,mfa_required)
            VALUES(?,?,'$argon2id$synthetic','ACTIVE',true,clock_timestamp(),false,true)
            """,account,"stage02e-"+account+"@example.test");
        jdbc.update("INSERT INTO platform.auth_companies(id,hostname,status,entitled,mfa_required) VALUES(?,?,'ACTIVE',false,false)",
            company,"stage02e-"+company+".example.test");
        jdbc.update("""
            INSERT INTO platform.company_memberships(account_id,company_id,membership_status,auth_role,mfa_required)
            VALUES(?,?,'ACTIVE','OWNER',false)
            """,account,company);
        jdbc.update("""
            INSERT INTO platform.company_profiles(company_id,business_name,contact_email,address_line1,city,country_code,currency_code,timezone,subdomain,administrative_status,selected_product_id)
            SELECT ?,?,'stage02e@example.test','1 Stage 02E','Test','LK','LKR','Asia/Colombo',?, 'ACTIVE',p.id
            FROM platform.catalog_products p WHERE p.code='mobile_shop'
            """,company,"Stage 02E "+company,"stage02e-"+company);
        fixture=new ScopedPaidCompanyFixture(jdbc,account,company,false);
    }

    @AfterEach
    void cleanup() {
        for(String prefix:upgradeFixtures) {
            jdbc.execute("DROP TABLE IF EXISTS billing."+prefix+"_evidence,billing."+prefix+"_outbox,billing."+prefix+"_history");
            jdbc.execute("DROP FUNCTION IF EXISTS billing."+prefix+"_guard(),billing."+prefix+"_eligibility(uuid,uuid),"
                +"billing."+prefix+"_record(uuid,uuid,boolean,uuid,text,text,uuid),"
                +"billing."+prefix+"_ack(uuid,uuid,boolean,uuid),billing."+prefix+"_claim(uuid)");
        }
        if(fixture!=null) fixture.close();
        if(jdbc!=null) {
            jdbc.update("DELETE FROM platform.company_profiles WHERE company_id=?",company);
            jdbc.update("DELETE FROM platform.company_memberships WHERE company_id=?",company);
            jdbc.update("DELETE FROM platform.auth_companies WHERE id=?",company);
            jdbc.update("DELETE FROM platform.accounts WHERE id=?",account);
            jdbc.execute("ALTER TABLE platform.catalog_products DISABLE TRIGGER catalog_products_controlled_mutation");
            try {
                jdbc.update("UPDATE platform.catalog_products SET provisioning_supported=? WHERE code='mobile_shop'",restoreProvisioning);
                jdbc.update("UPDATE platform.catalog_products SET provisioning_supported=? WHERE code='salon'",restoreSalonProvisioning);
            } finally {
                jdbc.execute("ALTER TABLE platform.catalog_products ENABLE TRIGGER catalog_products_controlled_mutation");
            }
            jdbc.execute("ALTER TABLE platform.catalog_plan_versions DISABLE TRIGGER catalog_plan_versions_immutable");
            try {
                jdbc.update("UPDATE platform.catalog_plan_versions SET state=?,published_at=CASE WHEN ?='PUBLISHED' THEN published_at ELSE NULL END,retired_at=NULL WHERE id=?",restorePlanState,restorePlanState,planVersion);
            } finally {
                jdbc.execute("ALTER TABLE platform.catalog_plan_versions ENABLE TRIGGER catalog_plan_versions_immutable");
            }
        }
    }

    @Test
    void missingEvidenceAndReplayCannotActivate() {
        assertThatThrownBy(()->jdbc.queryForObject(
            "SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,
            fixture.event(),fixture.token(),UUID.randomUUID()))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM billing.subscription_periods WHERE order_id=? AND state='PENDING_READINESS'",
            Long.class,fixture.order())).isOne();

        UUID generation=UUID.randomUUID();
        assertThat(jdbc.queryForObject(
            "SELECT billing.record_provisioning_readiness(?,?,true,?,lpad(?,64,'0'),lpad(?,64,'0'),?)",
            String.class,fixture.event(),fixture.token(),generation,"a","b",UUID.randomUUID()))
            .isEqualTo("READY");
        assertThatThrownBy(()->jdbc.queryForObject(
            "SELECT billing.record_provisioning_readiness(?,?,true,?,lpad(?,64,'0'),lpad(?,64,'0'),?)",
            String.class,fixture.event(),fixture.token(),UUID.randomUUID(),"c","d",UUID.randomUUID()))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void staleGenerationLeaseAndVerticalMismatchFailClosed() {
        UUID generation=UUID.randomUUID();
        jdbc.queryForObject(        "SELECT billing.record_provisioning_readiness(?,?,true,?,lpad(?,64,'0'),lpad(?,64,'0'),?)",
        String.class,fixture.event(),fixture.token(),generation,"a","b",UUID.randomUUID());

        jdbc.update("UPDATE billing.provisioning_outbox SET readiness_generation=? WHERE id=?",UUID.randomUUID(),fixture.event());
        assertThatThrownBy(()->jdbc.queryForObject(
            "SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,
            fixture.event(),fixture.token(),UUID.randomUUID()))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);
        jdbc.update("UPDATE billing.provisioning_outbox SET readiness_generation=? WHERE id=?",generation,fixture.event());

        jdbc.update("UPDATE billing.provisioning_outbox SET lease_until=clock_timestamp()-interval '1 second' WHERE id=?",fixture.event());
        assertThatThrownBy(()->jdbc.queryForObject(
            "SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,
            fixture.event(),fixture.token(),UUID.randomUUID()))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);

        jdbc.update("UPDATE billing.provisioning_outbox SET lease_until=clock_timestamp()+interval '45 seconds',state='PROCESSING' WHERE id=?",fixture.event());
        jdbc.update("UPDATE platform.company_profiles SET selected_product_id=(SELECT id FROM platform.catalog_products WHERE code='salon') WHERE company_id=?",company);
        assertThatThrownBy(()->jdbc.queryForObject(
            "SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,
            fixture.event(),fixture.token(),UUID.randomUUID()))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(jdbc.queryForObject(
            "SELECT valid_from IS NULL FROM billing.subscription_periods WHERE order_id=?",
            Boolean.class,fixture.order())).isTrue();
    }

    @Test
    void competingActivationReplayAnd720HourValidityHaveOneOutcome() throws Exception {
        UUID generation=UUID.randomUUID();
        jdbc.queryForObject(        "SELECT billing.record_provisioning_readiness(?,?,true,?,lpad(?,64,'0'),lpad(?,64,'0'),?)",
        String.class,fixture.event(),fixture.token(),generation,"a","b",UUID.randomUUID());
        try(var pool=Executors.newFixedThreadPool(2)) {
            var calls=pool.invokeAll(List.of(
                ()->jdbc.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,fixture.event(),fixture.token(),UUID.randomUUID()),
                ()->jdbc.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,fixture.event(),fixture.token(),UUID.randomUUID())));
            assertThat(calls.get(0).get()).isEqualTo("ACKNOWLEDGED");
            assertThat(calls.get(1).get()).isEqualTo("ACKNOWLEDGED");
        }
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM billing.subscription_periods WHERE order_id=? AND state='ALLOCATED'",
            Long.class,fixture.order())).isOne();
        assertThat(jdbc.queryForObject(
            "SELECT extract(epoch FROM(valid_until-valid_from))::bigint FROM billing.subscription_periods WHERE order_id=?",
            Long.class,fixture.order())).isEqualTo(2592000L);
    }

    @Test
    void falseReadinessUsesRetryAndDoesNotConsumePaidTime() {
        assertThat(jdbc.queryForObject(
            "SELECT billing.acknowledge_provisioning_readiness(?,?,false,?)",String.class,
            fixture.event(),fixture.token(),UUID.randomUUID())).isEqualTo("RETRY");
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM billing.subscription_periods WHERE order_id=? AND valid_from IS NULL AND valid_until IS NULL",
            Long.class,fixture.order())).isOne();
        jdbc.update("UPDATE billing.provisioning_outbox SET next_at=clock_timestamp()-interval '1 second' WHERE id=?",fixture.event());
        UUID next=jdbc.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,fixture.event());
        assertThat(next).isNotNull();
        UUID generation=UUID.randomUUID();
        assertThat(jdbc.queryForObject(
            "SELECT billing.record_provisioning_readiness(?,?,false,?,NULL,NULL,?)",
            String.class,fixture.event(),next,generation,UUID.randomUUID())).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject(
            "SELECT billing.acknowledge_provisioning_readiness(?,?,false,?)",String.class,
            fixture.event(),next,UUID.randomUUID())).isEqualTo("RETRY");
        assertThat(jdbc.queryForObject(
            "SELECT valid_from IS NULL FROM billing.subscription_periods WHERE order_id=?",
            Boolean.class,fixture.order())).isTrue();
    }

    @Test
    void failedReadinessCanRecoverOnANewClaimWithoutDeletingEvidence() {
        UUID failedGeneration=UUID.randomUUID();
        assertThat(record(false,fixture.token(),failedGeneration)).isEqualTo("FAILED");
        assertThat(acknowledge(fixture.token(),false)).isEqualTo("RETRY");
        jdbc.update("UPDATE billing.provisioning_outbox SET next_at=clock_timestamp()-interval '1 second' WHERE id=?",fixture.event());
        UUID next=jdbc.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,fixture.event());
        assertThat(next).isNotNull().isNotEqualTo(fixture.token());
        assertThat(record(true,next,UUID.randomUUID())).isEqualTo("READY");
        assertThat(acknowledge(next,true)).isEqualTo("ACKNOWLEDGED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM billing.provisioning_readiness_evidence WHERE event_id=? AND generation=? AND state='FAILED'",
            Long.class,fixture.event(),failedGeneration)).isOne();
        assertThat(jdbc.queryForObject("SELECT extract(epoch FROM(valid_until-valid_from))::bigint FROM billing.subscription_periods WHERE order_id=?",
            Long.class,fixture.order())).isEqualTo(2592000L);
    }

    @Test
    void replacementClaimCannotActivateWithTheExpiredClaimsEvidence() {
        UUID oldGeneration=UUID.randomUUID();
        assertThat(record(true,fixture.token(),oldGeneration)).isEqualTo("READY");
        jdbc.update("UPDATE billing.provisioning_outbox SET lease_until=clock_timestamp()-interval '1 second' WHERE id=?",fixture.event());
        UUID next=jdbc.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,fixture.event());
        assertThat(next).isNotNull().isNotEqualTo(fixture.token());
        assertThatThrownBy(()->acknowledge(next,true)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(record(true,next,UUID.randomUUID())).isEqualTo("READY");
        assertThat(acknowledge(next,true)).isEqualTo("ACKNOWLEDGED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM billing.provisioning_readiness_evidence WHERE event_id=? AND generation=?",
            Long.class,fixture.event(),oldGeneration)).isOne();
    }

    @Test
    void leaseExpiryWhileWaitingForTheEventLockPreventsActivation() throws Exception {
        assertThat(record(true,fixture.token(),UUID.randomUUID())).isEqualTo("READY");
        try(var blocker=jdbc.getDataSource().getConnection();var caller=jdbc.getDataSource().getConnection()) {
            blocker.setAutoCommit(false);
            try(var lock=blocker.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended('PROVISIONING|'||?::text,0))")) {
                lock.setObject(1,fixture.event());lock.execute();
            }
            var pool=Executors.newSingleThreadExecutor();
            try {
                int pid=backendPid(caller);
                var result=pool.submit(()->acknowledge(caller));
                awaitDatabaseLock(pid);
                // The expiry is after the call began, but before its lock is released.
                // No wall-clock sleep or enlarged lease is needed to reproduce this race.
                jdbc.update("UPDATE billing.provisioning_outbox SET lease_until=clock_timestamp() WHERE id=?",fixture.event());
                blocker.commit();
                assertThatThrownBy(()->result.get(10,TimeUnit.SECONDS)).hasCauseInstanceOf(SQLException.class);
                assertUnactivated();
            } finally {blocker.rollback();pool.close();}
        }
    }

    @Test
    void committedVerticalChangeDuringActivationIsRechecked() throws Exception {
        assertThat(record(true,fixture.token(),UUID.randomUUID())).isEqualTo("READY");
        try(var blocker=jdbc.getDataSource().getConnection();var caller=jdbc.getDataSource().getConnection()) {
            blocker.setAutoCommit(false);
            try(var change=blocker.prepareStatement("UPDATE platform.company_profiles SET selected_product_id=(SELECT id FROM platform.catalog_products WHERE code='salon') WHERE company_id=?")) {
                change.setObject(1,company);change.executeUpdate();
            }
            var pool=Executors.newSingleThreadExecutor();
            try {
                int pid=backendPid(caller);
                var result=pool.submit(()->acknowledge(caller));
                awaitDatabaseLock(pid);
                blocker.commit();
                assertThatThrownBy(()->result.get(10,TimeUnit.SECONDS)).hasCauseInstanceOf(SQLException.class);
                assertUnactivated();
            } finally {blocker.rollback();pool.close();}
        }
    }

    @Test
    void failedActivationAuditRollsBackPaidTimeAndOutboxTogether() throws Exception {
        assertThat(record(true,fixture.token(),UUID.randomUUID())).isEqualTo("READY");
        try(var c=jdbc.getDataSource().getConnection()) {
            c.setAutoCommit(false);
            try {
                try(var q=c.createStatement()) {
                    q.execute("CREATE FUNCTION billing.stage02e_audit_failure() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$ BEGIN RAISE EXCEPTION 'Stage 02E audit rollback probe'; END; $$");
                    q.execute("CREATE TRIGGER stage02e_audit_failure BEFORE INSERT ON billing.financial_audit_details FOR EACH ROW WHEN (NEW.operation='ACTIVATE_SUBSCRIPTION' AND NEW.order_id='"+fixture.order()+"'::uuid) EXECUTE FUNCTION billing.stage02e_audit_failure()");
                }
                assertThatThrownBy(()->acknowledge(c)).isInstanceOf(SQLException.class);
            } finally {c.rollback();}
        }
        assertUnactivated();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM billing.financial_audit_details WHERE order_id=? AND operation='ACTIVATE_SUBSCRIPTION'",Long.class,fixture.order())).isZero();
        assertThat(acknowledge(fixture.token(),true)).isEqualTo("ACKNOWLEDGED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM billing.financial_audit_details WHERE order_id=? AND operation='ACTIVATE_SUBSCRIPTION'",Long.class,fixture.order())).isOne();
    }

    @Test
    void ordinaryRuntimeCannotReadEvidenceOrInvokeAnotherCompanysActivation() throws Exception {
        try(var c=DriverManager.getConnection(
            "jdbc:postgresql://"+required("TEST_DB_HOST")+":"+required("TEST_DB_PORT")+"/hich_erp_test",
            required("TEST_DB_RUNTIME_USER"),required("TEST_DB_RUNTIME_PASSWORD"))) {
            for(String sql:List.of("SELECT * FROM billing.provisioning_readiness_evidence",
                "SELECT billing.provisioning_eligibility('"+fixture.event()+"','"+fixture.token()+"')",
                "SELECT billing.acknowledge_provisioning_readiness('"+fixture.event()+"','"+fixture.token()+"',true,'"+UUID.randomUUID()+"')")) {
                try(var q=c.createStatement()) {
                    assertThatThrownBy(()->q.execute(sql)).isInstanceOfSatisfying(SQLException.class,e->assertThat(e.getSQLState()).isEqualTo("42501"));
                }
            }
        }
        assertThatThrownBy(()->jdbc.queryForObject("SELECT billing.record_provisioning_readiness(?,?,true,?,repeat('a',64),repeat('b',64),?)",
            String.class,UUID.randomUUID(),fixture.token(),UUID.randomUUID(),UUID.randomUUID())).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertUnactivated();
    }

    @Test
    void populatedLegacyAcknowledgementReproducesV27FailureWithoutTheBridge(@TempDir Path directory) throws Exception {
        var upgrade=legacyUpgrade(directory,false,false);
        assertThatThrownBy(upgrade::migrate).satisfies(error->assertThat(sqlState(error)).isEqualTo("23514"));
        assertThat(upgrade.info().current().getVersion().getVersion()).isEqualTo("26");
        assertLegacyRollback();
    }

    @Test
    void populatedLegacyAcknowledgementUpgradesWithoutInventingReadinessOrExtendingPaidTime(@TempDir Path directory) throws Exception {
        var upgrade=legacyUpgrade(directory,true,false);
        assertThat(upgrade.migrate().migrationsExecuted).isEqualTo(7);
        upgrade.validate();
        assertLegacyUpgrade();
    }

    @Test
    void failedPopulatedUpgradeRollsBackAndRetriesWithoutRepair(@TempDir Path directory) throws Exception {
        var upgrade=legacyUpgrade(directory,true,true);
        assertThatThrownBy(upgrade::migrate).satisfies(error->assertThat(sqlState(error)).isEqualTo("22012"));
        assertThat(upgrade.info().current().getVersion().getVersion()).isEqualTo("26");
        assertLegacyRollback();
        // Only this failed, unapplied fixture copy changes. Canonical applied SQL is never edited.
        Files.writeString(directory.resolve("V27__billing_readiness_generation_fence.sql"),fixtureV27Sql);
        assertThat(upgrade.migrate().migrationsExecuted).isEqualTo(6);
        upgrade.validate();
        assertLegacyUpgrade();
    }

    private Flyway legacyUpgrade(Path directory,boolean bridge,boolean fail) throws Exception {
        assertThat(record(true,fixture.token(),UUID.randomUUID())).isEqualTo("READY");
        assertThat(acknowledge(fixture.token(),true)).isEqualTo("ACKNOWLEDGED");
        originalPaidData=paidData();
        originalCanonicalHistory=jdbc.queryForList("SELECT * FROM billing.flyway_schema_history ORDER BY installed_rank");
        String fixtureId=UUID.randomUUID().toString().replace("-","").substring(0,16);
        upgradePrefix="p07e_"+fixtureId;
        upgradeFixtures.add(upgradePrefix);
        jdbc.execute("CREATE TABLE billing."+upgradePrefix+"_outbox (LIKE billing.provisioning_outbox INCLUDING DEFAULTS INCLUDING CONSTRAINTS)");
        jdbc.execute("ALTER TABLE billing."+upgradePrefix+"_outbox DROP COLUMN readiness_generation CASCADE");
        jdbc.execute("ALTER TABLE billing."+upgradePrefix+"_outbox ADD PRIMARY KEY(id),"
            +"ADD FOREIGN KEY(subscription_id) REFERENCES billing.subscriptions(id)");
        jdbc.update("INSERT INTO billing."+upgradePrefix+"_outbox(id,subscription_id,schema_version,state,attempts,next_at,lease_token,lease_until,ack_token)"
            +" SELECT id,subscription_id,schema_version,state,attempts,next_at,lease_token,lease_until,ack_token FROM billing.provisioning_outbox WHERE id=?",fixture.event());
        originalAcknowledgement=legacyAcknowledgement();
        for(String filename:List.of("V26__billing_readiness_evidence_and_activation_fence.sql",
            "V27__billing_readiness_generation_fence.sql","V28__billing_readiness_failure_fence.sql",
            "V29__billing_readiness_profile_alias_correction.sql","V30__billing_readiness_row_alias_correction.sql",
            "V31__billing_readiness_claim_and_lock_fence.sql","V32__billing_review_period_readiness_selection.sql")) {
            String sql=new org.springframework.core.io.ClassPathResource("db/migration/billing/"+filename)
                .getContentAsString(StandardCharsets.UTF_8);
            // Map only fixture object identifiers. Function logic and migration ordering stay intact.
            sql=sql.replace("billing.provisioning_readiness_evidence","billing."+upgradePrefix+"_evidence")
                .replace("billing.provisioning_outbox","billing."+upgradePrefix+"_outbox")
                .replace("billing.guard_readiness_evidence_mutation","billing."+upgradePrefix+"_guard")
                .replace("billing.provisioning_eligibility","billing."+upgradePrefix+"_eligibility")
                .replace("billing.record_provisioning_readiness","billing."+upgradePrefix+"_record")
                .replace("billing.acknowledge_provisioning_readiness","billing."+upgradePrefix+"_ack")
                .replace("billing.claim_provisioning_event","billing."+upgradePrefix+"_claim")
                .replace("provisioning_one_ready_evidence",upgradePrefix+"_ready_idx")
                .replace("provisioning_outbox_event_subscription_unique",upgradePrefix+"_event_sub")
                .replace("provisioning_readiness_evidence_event_id_key",upgradePrefix+"_evidence_event_id_key")
                .replace("readiness_evidence_claim_unique",upgradePrefix+"_claim_unique")
                .replace("readiness_ready_digests_required",upgradePrefix+"_digests_required");
            if(filename.startsWith("V27__")) {
                fixtureV27Sql=sql;
                if(fail)sql+="\nSELECT 1/0;\n";
            }
            Files.writeString(directory.resolve(filename),sql);
        }
        var configuration=Flyway.configure().dataSource(jdbc.getDataSource())
            .locations("filesystem:"+directory.toAbsolutePath()).schemas("billing").defaultSchema("billing")
            .table(upgradePrefix+"_history").baselineVersion("25").baselineDescription("Isolated Stage 02E upgrade fixture")
            .baselineOnMigrate(false).createSchemas(false).cleanDisabled(true).validateOnMigrate(true).failOnMissingLocations(true);
        if(bridge)configuration.callbacks(new LegacyReadinessUpgrade(fixtureId));
        var upgrade=configuration.load();
        // This independent fixture history avoids replaying V1-V25 or changing canonical histories.
        upgrade.baseline();
        return upgrade;
    }

    private Map<String,Object> legacyAcknowledgement() {
        return jdbc.queryForMap("SELECT id,subscription_id,schema_version,state,attempts,next_at,lease_token,lease_until,ack_token"
            +" FROM billing."+upgradePrefix+"_outbox WHERE id=?",fixture.event());
    }

    private Map<String,Object> paidData() {
        return jdbc.queryForMap("""
            SELECT to_jsonb(p)::text AS paid_period,to_jsonb(t)::text AS verified_payment,
                to_jsonb(s)::text AS subscription,
                (SELECT count(*) FROM billing.financial_audit_details a WHERE a.order_id=p.order_id) AS audits
            FROM billing.subscription_periods p
            JOIN billing.payment_transactions t ON t.id=p.transaction_id
            JOIN billing.subscriptions s ON s.id=p.subscription_id WHERE p.order_id=?
            """,fixture.order());
    }

    private void assertLegacyRollback() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_schema='billing' AND table_name=?"
            +" AND column_name='readiness_generation'",Long.class,upgradePrefix+"_outbox")).isZero();
        assertThat(legacyAcknowledgement()).isEqualTo(originalAcknowledgement);
        assertCanonicalPurchaseUnchanged();
    }

    private void assertLegacyUpgrade() {
        assertThat(legacyAcknowledgement()).isEqualTo(originalAcknowledgement);
        assertThat(jdbc.queryForObject("SELECT readiness_generation FROM billing."+upgradePrefix+"_outbox WHERE id=?",
            UUID.class,fixture.event())).isEqualTo(fixture.event());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM billing."+upgradePrefix+"_evidence",Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT billing."+upgradePrefix+"_ack(?,?,true,?)",String.class,
            fixture.event(),fixture.token(),UUID.randomUUID())).isEqualTo("ACKNOWLEDGED");
        assertThatThrownBy(()->jdbc.queryForObject("SELECT billing."+upgradePrefix+"_record(?,?,true,?,repeat('a',64),repeat('b',64),?)",
            String.class,fixture.event(),fixture.token(),UUID.randomUUID(),UUID.randomUUID()))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertCanonicalPurchaseUnchanged();
    }

    private void assertCanonicalPurchaseUnchanged() {
        assertThat(paidData()).isEqualTo(originalPaidData);
        assertThat(jdbc.queryForList("SELECT * FROM billing.flyway_schema_history ORDER BY installed_rank")).isEqualTo(originalCanonicalHistory);
        assertThat(jdbc.queryForObject("SELECT extract(epoch FROM(valid_until-valid_from))::bigint"
            +" FROM billing.subscription_periods WHERE order_id=?",Long.class,fixture.order())).isEqualTo(2592000L);
    }

    private String sqlState(Throwable error) {
        for(Throwable cause=error;cause!=null;cause=cause.getCause())
            if(cause instanceof SQLException sql)return sql.getSQLState();
        return null;
    }

    private String record(boolean ready,UUID token,UUID generation) {
        return jdbc.queryForObject("SELECT billing.record_provisioning_readiness(?,?,?,?,?,?,?)",String.class,
            fixture.event(),token,ready,generation,ready?"a".repeat(64):null,ready?"b".repeat(64):null,UUID.randomUUID());
    }

    private String acknowledge(UUID token,boolean ready) {
        return jdbc.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,?,?)",String.class,
            fixture.event(),token,ready,UUID.randomUUID());
    }

    private String acknowledge(Connection c) throws SQLException {
        try(var q=c.prepareStatement("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)")) {
            q.setQueryTimeout(10);q.setObject(1,fixture.event());q.setObject(2,fixture.token());q.setObject(3,UUID.randomUUID());
            try(var r=q.executeQuery()){r.next();return r.getString(1);}
        }
    }

    private int backendPid(Connection c) throws SQLException {
        try(var q=c.createStatement();var r=q.executeQuery("SELECT pg_backend_pid()")){r.next();return r.getInt(1);}
    }

    private void awaitDatabaseLock(int pid) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(System.nanoTime()<deadline) {
            if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM pg_locks WHERE pid=? AND NOT granted)",Boolean.class,pid)))return;
            Thread.sleep(10);
        }
        throw new AssertionError("Activation did not reach the expected PostgreSQL lock");
    }

    private void assertUnactivated() {
        assertThat(jdbc.queryForObject("SELECT valid_from IS NULL AND valid_until IS NULL AND state='PENDING_READINESS' FROM billing.subscription_periods WHERE order_id=?",
            Boolean.class,fixture.order())).isTrue();
        assertThat(jdbc.queryForObject("SELECT state FROM billing.provisioning_outbox WHERE id=?",String.class,fixture.event())).isEqualTo("PROCESSING");
    }

    private static String required(String name) {
        String value=System.getenv(name);
        if(value==null||value.isBlank())throw new IllegalStateException("Missing "+name);
        return value;
    }
}
