package com.saaserp.erp.config;

import java.sql.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import static org.junit.jupiter.api.Assertions.*;

/** Exact owned side-stream fixture on TEST only; never resets a database or changes base histories. */
class CoreSchemaMigrationsPostgresTest {
    @Test void freshControlStreamAndPopulatedReentryPreserveBaseAndRejectHistoryTampering()throws Exception {
        String host=required("TEST_DB_HOST"),database=required("TEST_DB_NAME"),user=required("TEST_DB_MIGRATION_USER");
        if(!database.equals("hich_erp_test")||!user.equals("hich_migrator_test")
                ||!(host.equals("saas2-sonar-verification-db")||("true".equals(System.getenv("GITHUB_ACTIONS"))&&host.equals("localhost"))))throw new IllegalStateException("Isolated TEST target required");
        var source=new DriverManagerDataSource("jdbc:postgresql://"+host+":"+required("TEST_DB_PORT")+"/hich_erp_test?connectTimeout=5&socketTimeout=15",user,required("TEST_DB_MIGRATION_PASSWORD"));
        boolean owned=false;
        String before;
        boolean baseline;
        try(var connection=source.getConnection();var query=connection.createStatement()) {
            try(var lock=query.executeQuery("SELECT pg_try_advisory_lock(702002)")){assertTrue(lock.next());assertTrue(lock.getBoolean(1),"Central migration is active; no fixture mutation authorized");}
            try(var rows=query.executeQuery("SELECT current_user='hich_migrator_test' AND current_user=session_user AND current_database()='hich_erp_test', to_regclass('platform.erp_core_schema_history') IS NULL AND to_regclass('platform.erp_core_feature_bindings') IS NULL AND to_regclass('platform.erp_core_readiness') IS NULL AND to_regprocedure('platform.authorize_erp_core_operation(text,text)') IS NULL,to_regprocedure('platform.next_tenant_idle_reclaim(uuid)') IS NULL")) {
                assertTrue(rows.next());assertTrue(rows.getBoolean(1));baseline=rows.getBoolean(3);
                if("true".equals(System.getenv("HICH_TEST_BASELINE_POLICY")))assertTrue(baseline,"Launch verification must retain inactive V49");
                if(!rows.getBoolean(2)) {CoreSchemaMigrations.run(source);return;} // Pre-existing installation is validated, never adopted or removed.
            }
            before=fingerprint(query);owned=true;
            try {
                assertThrows(IllegalStateException.class,()->com.saaserp.erp.platform.tenancy.infrastructure.TenantCoreManifest.requirePrerequisites(connection));
                try(var predecessors=query.executeQuery("SELECT count(*)=4 AND bool_and(encode(sha256(convert_to(p.prosrc,'UTF8')),'hex')=expected.digest) FROM (VALUES ('platform.guard_tenant_migration_history()','acc348db22d86c44dc3b8e74cdd10f4dcd96eea5408f69b649589c5e3240cc19'),('provisioning_security.inspect_owned_tenant_schema(uuid,text)','861930112a1dca504f0392d71d968f04e3c21fbbe093c8b7aee1171997cc2112'),('provisioning_security.activate_tenant_attempt(uuid)','c80c84f720ff6858d1147beec560b25d4a0cbc84e9a330c52428d39bf04387e2'),('provisioning_security.finalize_runtime_renewal(uuid)','79913c8526085c223aacbe41c03a5460f16764f7a874f9126131d65b9349078f')) expected(signature,digest) JOIN pg_proc p ON p.oid=to_regprocedure(expected.signature)")) {
                    assertTrue(predecessors.next());assertTrue(predecessors.getBoolean(1),"Installed core predecessors differ from independently reviewed definitions");
                }
                CoreSchemaMigrations.run(source);
                assertEquals("2",CoreSchemaMigrations.migration(source).info().current().getVersion().getVersion());
                query.executeUpdate("INSERT INTO platform.erp_core_feature_bindings VALUES('mobile_shop','erp.inventory.read','erp.inventory')");
                CoreSchemaMigrations.run(source);
                try(var rows=query.executeQuery("SELECT count(*) FROM platform.erp_core_feature_bindings")){assertTrue(rows.next());assertEquals(1,rows.getInt(1));}
                try(var rows=query.executeQuery("SELECT platform.authorize_erp_core_operation('erp.inventory','03706ada347476bcbc1f576454af304dae73c5179f25534396c3d6d9d71cf326'), has_function_privilege('hich_runtime_test','platform.authorize_erp_core_operation(text,text)','EXECUTE'),to_regprocedure('platform.next_tenant_idle_reclaim(uuid)') IS NULL")) {
                    assertTrue(rows.next());assertFalse(rows.getBoolean(1));assertFalse(rows.getBoolean(2));assertEquals(baseline,rows.getBoolean(3));
                }
                query.executeUpdate("UPDATE platform.erp_core_schema_history SET checksum=checksum+1 WHERE version='1'");
                try{assertThrows(org.flywaydb.core.api.FlywayException.class,()->CoreSchemaMigrations.run(source));}
                finally{query.executeUpdate("UPDATE platform.erp_core_schema_history SET checksum=checksum-1 WHERE version='1'");}
                assertEquals(before,fingerprint(query));
            } finally {
                if(owned) {
                    // Names were absent before this test. Do not use CASCADE or touch base functions/tables.
                    query.execute("DROP FUNCTION IF EXISTS platform.erp_core_upgrade_receipt(uuid,uuid)");
                    query.execute("DROP FUNCTION IF EXISTS platform.quarantine_erp_core_integrity(uuid,uuid)");
                    query.execute("DROP FUNCTION IF EXISTS platform.finish_erp_core_upgrade(uuid,uuid,text)");
                    query.execute("DROP FUNCTION IF EXISTS platform.attest_erp_core_readiness(uuid,boolean)");
                    query.execute("DROP FUNCTION IF EXISTS platform.grant_erp_core_runtime(uuid)");
                    query.execute("DROP FUNCTION IF EXISTS tenant_admission.authorize_erp_core_operation(text,text)");
                    query.execute("DROP FUNCTION IF EXISTS platform.reserve_erp_core_nonce(uuid,text)");
                    query.execute("DROP FUNCTION IF EXISTS platform.enforce_erp_core_migration()");
                    query.execute("DROP FUNCTION IF EXISTS platform.bind_erp_core_upgrade(uuid)");
                    query.execute("DROP FUNCTION IF EXISTS platform.erp_core_upgrade_ready(uuid,uuid)");
                    query.execute("DROP FUNCTION IF EXISTS platform.start_erp_core_upgrade(uuid,uuid,integer)");
                    query.execute("DROP FUNCTION IF EXISTS platform.prepare_erp_core_upgrade(uuid,uuid,uuid,bigint)");
                    query.execute("DROP FUNCTION IF EXISTS platform.lock_erp_core_upgrade(uuid,uuid)");
                    query.execute("DROP FUNCTION IF EXISTS platform.claim_erp_core_upgrade(uuid)");
                    query.execute("DROP FUNCTION IF EXISTS platform.lock_erp_core_authority(uuid,text)");
                    query.execute("DROP FUNCTION IF EXISTS platform.erp_core_upgrade_eligible(uuid,text)");
                    query.execute("DROP FUNCTION IF EXISTS platform.audit_erp_core_upgrade(uuid,text)");
                    query.execute("DROP TABLE IF EXISTS platform.erp_core_upgrade_audit");
                    query.execute("DROP TABLE IF EXISTS platform.erp_core_upgrade_receipts");
                    query.execute("DROP TABLE IF EXISTS platform.erp_core_upgrade_jobs");
                    query.execute("DROP FUNCTION IF EXISTS platform.authorize_erp_core_operation(text,text)");
                    query.execute("DROP FUNCTION IF EXISTS platform.erp_core_attempt_ready(uuid)");
                    query.execute("DROP FUNCTION IF EXISTS platform.invalidate_erp_core_attempt(uuid)");
                    query.execute("DROP TABLE IF EXISTS platform.erp_core_feature_bindings");
                    query.execute("DROP TABLE IF EXISTS platform.erp_core_readiness");
                    query.execute("DROP TABLE IF EXISTS platform.erp_core_schema_history");
                    assertEquals(before,fingerprint(query));
                }
            }
        }
    }
    private static String fingerprint(Statement query)throws SQLException {
        try(var rows=query.executeQuery("SELECT platform.central_history_fingerprint()||':'||billing.central_history_fingerprint()")){if(!rows.next())throw new SQLException("History unavailable");return rows.getString(1);}
    }
    private static String required(String key){String value=System.getenv(key);if(value==null||value.isBlank())throw new IllegalStateException("Required TEST environment missing: "+key);return value;}
}
