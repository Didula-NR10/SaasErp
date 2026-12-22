package com.saaserp.erp.shared.tenant.infrastructure.credential;

import com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeStore;
import com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeWorker;
import java.util.*;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

/** Explicit standalone TEST acceptance, never discovered or installed by ordinary Maven tests. */
public final class Phase08CoreNativeAcceptance {
    private Phase08CoreNativeAcceptance() { }
    public static void main(String[] args)throws Exception {
        if(args.length!=1||!Set.of("--authorized-native-test","--recover-owned-native-test").contains(args[0])
                ||!"true".equals(System.getenv("HICH_TEST_BASELINE_POLICY")))throw new IllegalArgumentException("Explicit launch TEST verification authorization required");
        String bundle=System.getenv("PHASE08_NATIVE_BUNDLE_SHA");
        if(bundle==null||!bundle.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Pinned acceptance bundle required");
        TenantCredentialDatabaseFixture.requirePrivate(Path.of(System.getenv("HICH_TENANT_TEST_DIRECTORY"),"provisioner.properties"),false);
        boolean recoverMode=args[0].equals("--recover-owned-native-test");
        try(var journal=new NativeAcceptanceJournal(recoverMode)) {
        if(recoverMode){recoverOwned(journal);return;}
        Path report=Path.of("target/phase08-native/report.json");Files.createDirectories(report.getParent());
        Files.writeString(report,"{\"status\":\"FAIL\",\"reason\":\"Native acceptance incomplete; inspect restricted local log\"}\n");
        List<UUID> owned=new ArrayList<>();String base;
        try(var f=new Phase07ProvisioningFixture(Set.of(),journal::company,journal::account)) {
            base=fingerprint(f);
            assertEquals(0,f.jdbc.queryForObject("SELECT count(*) FROM platform.erp_core_upgrade_jobs WHERE state NOT IN ('COMPLETED','QUARANTINED')",Integer.class),"Unrelated upgrade is pending");
            assertEquals(0,f.jdbc.queryForObject("SELECT count(*) FROM platform.tenant_product_resources r WHERE platform.erp_core_upgrade_eligible(r.company_id,r.product_code) AND NOT EXISTS(SELECT FROM platform.erp_core_readiness c WHERE c.company_id=r.company_id)",Integer.class),"Unrelated READY tenants must not be claimed by this fixture");
            journal.checkpoint("legacy-upgrade-no-billing-effects");
            var legacy=f.company();owned.add(legacy.id());var old=f.store();f.activate(legacy,old);
            assertEquals(0,version(f,legacy.id(),"3"));String financial=financial(f,legacy.id());
            old.close();
            var upgrade=f.store(true);
            assertEquals(TenantCoreUpgradeWorker.Result.COMPLETED,new TenantCoreUpgradeWorker(upgrade).runOnce());
            assertEquals(financial,financial(f,legacy.id()));assertEquals(1,version(f,legacy.id(),"3"));
            assertEquals(1,f.jdbc.queryForObject("SELECT count(*) FROM platform.erp_core_upgrade_receipts WHERE company_id=? AND outcome='COMPLETED'",Integer.class,legacy.id()));
            UUID migratedCredential=f.jdbc.queryForObject("SELECT credential_job FROM platform.erp_core_upgrade_jobs WHERE company_id=?",UUID.class,legacy.id());
            assertEquals(JdbcTenantCredentialControl.State.REVOKED,f.f.control.state(migratedCredential));
            checkRuntime(f,legacy.id(),f.jdbc.queryForObject("SELECT generation FROM platform.tenant_runtime_credentials WHERE company=? AND state='ACTIVE'",Long.class,legacy.id()));
            journal.passed("legacy-upgrade-no-billing-effects");
            journal.checkpoint("committed-migration-recovery");
            // A failed prepare before credential stage must be fenced without issuing the abandoned login.
            upgrade.close();
            var unstaged=f.company();owned.add(unstaged.id());var legacyPreparation=f.store();f.activate(unstaged,legacyPreparation);legacyPreparation.close();
            String unstagedFinancial=financial(f,unstaged.id());
            var unstagedWorker=f.store(true);var abandoned=unstagedWorker.claimUpgrade().orElseThrow();var abandonedCredential=unstagedWorker.prepareUpgrade(abandoned);unstagedWorker.close();
            assertEquals(1,f.jdbc.update("UPDATE platform.erp_core_upgrade_jobs SET lease_until=clock_timestamp()-interval '1 second' WHERE id=? AND company_id=? AND state='PREPARED'",abandoned.job(),unstaged.id()));
            var preparedSuccessor=f.store(true);assertEquals(TenantCoreUpgradeWorker.Result.COMPLETED,new TenantCoreUpgradeWorker(preparedSuccessor).runOnce());
            assertEquals(JdbcTenantCredentialControl.State.REVOKED,f.f.control.state(abandonedCredential));assertEquals(1,version(f,unstaged.id(),"3"));assertEquals(unstagedFinancial,financial(f,unstaged.id()));preparedSuccessor.close();
            // Actual migration committed, then control process lost before completion. New owner must revoke first.
            var recovery=f.company();owned.add(recovery.id());var recoveryPreparation=f.store();f.activate(recovery,recoveryPreparation);recoveryPreparation.close();String recoveryFinancial=financial(f,recovery.id());
            var migrationWorker=f.store(true);var claim=migrationWorker.claimUpgrade().orElseThrow();var credential=migrationWorker.prepareUpgrade(claim);migrationWorker.migrateUpgrade(claim,credential);
            assertEquals(1,version(f,recovery.id(),"3"));migrationWorker.close();
            assertEquals(1,f.jdbc.update("UPDATE platform.erp_core_upgrade_jobs SET lease_until=clock_timestamp()-interval '1 second' WHERE id=? AND company_id=?",claim.job(),recovery.id()));
            var successor=f.store(true);assertEquals(TenantCoreUpgradeWorker.Result.COMPLETED,new TenantCoreUpgradeWorker(successor).runOnce());
            assertEquals(recoveryFinancial,financial(f,recovery.id()));assertEquals(1,version(f,recovery.id(),"3"));
            assertEquals(2,f.jdbc.queryForObject("SELECT attempts FROM platform.erp_core_upgrade_jobs WHERE id=?",Integer.class,claim.job()));
            journal.passed("committed-migration-recovery");journal.checkpoint("stale-token-and-wrong-identity-denial");
            var stale=assertThrows(RuntimeException.class,()->successor.inspectUpgrade(claim));assertTrue(stale.getMessage().contains("sqlState=P0002")); // stale token
            var wrongIdentity=assertThrows(RuntimeException.class,()->f.jdbc.queryForObject("SELECT provisioning_security.inspect_core_upgrade(?,?)",String.class,claim.job(),claim.token()));assertEquals("42501",sqlState(wrongIdentity)); // wrong identity
            journal.passed("stale-token-and-wrong-identity-denial");journal.checkpoint("fresh-v3-activation");
            var fresh=f.company();owned.add(fresh.id());f.activate(fresh,successor);assertEquals(1,version(f,fresh.id(),"3"));
            journal.passed("fresh-v3-activation");journal.checkpoint("renewal");
            long first=f.jdbc.queryForObject("SELECT generation FROM platform.tenant_runtime_credentials WHERE company=? AND state='ACTIVE'",Long.class,fresh.id());
            try(var renewal=new com.saaserp.erp.platform.billing.infrastructure.ScopedPaidCompanyFixture(f.jdbc,fresh.purchaser(),fresh.id(),false,"mobile_shop",false,false)) {
                successor.maintenance();long second=f.jdbc.queryForObject("SELECT generation FROM platform.tenant_runtime_credentials WHERE company=? AND state='ACTIVE'",Long.class,fresh.id());assertEquals(first+1,second);
                checkRuntime(f,fresh.id(),second);successor.maintenance();assertEquals(second,f.jdbc.queryForObject("SELECT generation FROM platform.tenant_runtime_credentials WHERE company=? AND state='ACTIVE'",Long.class,fresh.id()));
            }
            journal.passed("renewal");
            assertEquals(0,f.jdbc.queryForObject("SELECT count(*) FROM platform.erp_core_feature_bindings",Integer.class),"Unapproved feature mappings must stay absent");
            var actor=f.manager(fresh);f.workload(fresh);f.workload(legacy);var runtime=f.runtime();
            org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(actor,null,List.of()));
            try {
                journal.checkpoint("cross-tenant-denial");
                var crossEntered=new java.util.concurrent.atomic.AtomicBoolean();var crossState=new java.util.concurrent.atomic.AtomicReference<String>();
                assertThrows(org.springframework.security.access.AccessDeniedException.class,()->runtime.execute(actor,"mobile_shop","erp.inventory.read",(c,s)->{
                    crossEntered.set(true);try(var q=c.createStatement()){q.executeQuery("SELECT * FROM tenant_"+legacy.id().toString().replace("-","")+".business_probe");}
                    catch(java.sql.SQLException denied){crossState.set(denied.getSQLState());throw denied;}return null;
                }));
                assertTrue(crossEntered.get(),"Cross-tenant SQL callback must execute");assertEquals("42501",crossState.get());journal.passed("cross-tenant-denial");
                journal.checkpoint("rollback");
                var rollbackEntered=new java.util.concurrent.atomic.AtomicBoolean();var rowsWritten=new java.util.concurrent.atomic.AtomicInteger();
                assertThrows(org.springframework.security.access.AccessDeniedException.class,()->runtime.execute(actor,"mobile_shop","erp.inventory.write",(c,s)->{
                    try(var q=c.createStatement()){rowsWritten.set(q.executeUpdate("UPDATE "+s+".business_probe SET quantity=quantity+1,version=version+1 WHERE id=1"));}
                    rollbackEntered.set(true);throw new IllegalStateException("Synthetic rollback");
                }));
                assertTrue(rollbackEntered.get(),"Application exception must follow a successful write");assertEquals(1,rowsWritten.get());
                assertEquals(Long.valueOf(0),runtime.execute(actor,"mobile_shop","erp.inventory.read",(c,s)->{try(var q=c.createStatement();var r=q.executeQuery("SELECT sum(version) FROM "+s+".business_probe")){r.next();return r.getLong(1);}}));journal.passed("rollback");
                journal.checkpoint("feature-fail-closed");
                var unit=new com.saaserp.erp.platform.tenancy.infrastructure.JdbcTenantUnitOfWork(runtime,new com.saaserp.erp.shared.tenant.infrastructure.persistence.JdbcTenantTransaction(),()->actor);
                boolean featureAllowed=runtime.execute(actor,"mobile_shop","erp.inventory.read",(c,s)->{
                    try(var q=c.prepareStatement("SELECT tenant_admission.authorize_erp_core_operation(?,?)")){
                        q.setString(1,"erp.inventory");q.setString(2,com.saaserp.erp.platform.tenancy.infrastructure.TenantCoreManifest.digest());
                        try(var rows=q.executeQuery()){assertTrue(rows.next());return rows.getBoolean(1);}
                    }
                });
                assertFalse(featureAllowed,"Empty feature mapping must return false through the actual runtime wrapper");
                var forbiddenWork=new java.util.concurrent.atomic.AtomicBoolean();
                assertThrows(org.springframework.security.access.AccessDeniedException.class,()->unit.execute(new com.saaserp.erp.shared.tenant.application.TenantUnitOfWork.Operation("mobile_shop","erp.inventory.read","erp.inventory"),()->{forbiddenWork.set(true);return null;}));
                assertFalse(forbiddenWork.get());journal.passed("feature-fail-closed");
            } finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
            assertEquals(base,fingerprint(f));
        }
        journal.checkpoint("exact-cleanup");
        // Exact fixture close must remove owned jobs/receipts/readiness/tenant roles and reservations.
        try(var db=new TenantCredentialDatabaseFixture()) {
            var jdbc=new org.springframework.jdbc.core.JdbcTemplate(db.migration);
            assertEquals(base,jdbc.queryForObject("SELECT platform.central_history_fingerprint()||':'||billing.central_history_fingerprint()",String.class));
            for(UUID company:owned) {
                assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM platform.tenant_registry WHERE company_id=?",Integer.class,company));
                assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM platform.erp_core_upgrade_jobs WHERE company_id=?",Integer.class,company));
                assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM platform.tenant_operation_contexts WHERE company_id=?",Integer.class,company));
                assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM platform.tenant_pool_generation WHERE company=?",Integer.class,company));
                assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM pg_namespace WHERE nspname=?",Integer.class,"tenant_"+company.toString().replace("-","")));
            }
        }
        try(var db=new TenantCredentialDatabaseFixture()){
            assertTrue(ownedAbsent(journal,new org.springframework.jdbc.core.JdbcTemplate(db.migration),db.directory),"All journal-owned SQL state must be absent");
        }
        journal.passed("exact-cleanup");
        Files.writeString(report,"{\"status\":\"PASS\",\"protocol\":\"phase08-native-stabilized-v1\",\"bundle\":\""+bundle+"\",\"cases\":[\"legacy-upgrade-no-billing-effects\",\"committed-migration-recovery\",\"stale-token-and-wrong-identity-denial\",\"fresh-v3-activation\",\"renewal\",\"cross-tenant-denial\",\"rollback\",\"feature-fail-closed\",\"exact-cleanup\"]}\n");
        journal.state("COMPLETE");
        System.out.println("PASS: Phase08 native report target/phase08-native/report.json");
        }
    }
    private static void recoverOwned(NativeAcceptanceJournal journal)throws Exception {
        journal.checkpoint("owned-recovery");
        try(var db=new TenantCredentialDatabaseFixture()) {
            var jdbc=new org.springframework.jdbc.core.JdbcTemplate(db.migration);
            if(ownedAbsent(journal,jdbc,db.directory)){journal.state("RECOVERED");System.out.println("PASS owned fixture state already absent; recovery metadata only");return;}
        }
        try(var f=new Phase07ProvisioningFixture(journal.companies(),(company,account)->{throw new IllegalStateException("Recovery cannot create fixtures");},account->{throw new IllegalStateException("Recovery cannot create accounts");})) {
            for(UUID account:journal.accounts()) {
                if(Boolean.TRUE.equals(f.jdbc.queryForObject("SELECT EXISTS(SELECT FROM platform.company_memberships WHERE account_id=?)",Boolean.class,account)))throw new IllegalStateException("Owned account still has memberships; stop");
                f.jdbc.update("DELETE FROM platform.accounts WHERE id=? AND normalized_email LIKE 'phase07-%@example.test'",account);
            }
            for(UUID company:journal.companies())assertEquals(0,f.jdbc.queryForObject("SELECT count(*) FROM platform.company_profiles WHERE company_id=?",Integer.class,company));
        }
        try(var db=new TenantCredentialDatabaseFixture()){
            if(!ownedAbsent(journal,new org.springframework.jdbc.core.JdbcTemplate(db.migration),db.directory))throw new IllegalStateException("Owned fixture state remains after guarded recovery");
        }
        journal.state("RECOVERED");System.out.println("PASS exact journal-scoped recovery; no unrelated fixture removed");
    }
    private static boolean ownedAbsent(NativeAcceptanceJournal journal,org.springframework.jdbc.core.JdbcTemplate jdbc,Path directory){
        if(Files.exists(directory.resolve("phase07-catalog-before.properties")))return false;
        for(UUID company:journal.companies()) {
            String pattern="^hich_t_[orm]_"+company.toString().replace("-","")+"(_g[0-9]+)?$";
            if(jdbc.queryForObject("SELECT (SELECT count(*) FROM platform.company_profiles WHERE company_id=?)+(SELECT count(*) FROM platform.tenant_registry WHERE company_id=?)+(SELECT count(*) FROM platform.erp_core_upgrade_jobs WHERE company_id=?)+(SELECT count(*) FROM pg_namespace WHERE nspname=?)+(SELECT count(*) FROM pg_roles WHERE rolname ~ ?)+(SELECT count(*) FROM platform.tenant_operation_contexts WHERE company_id=?)+(SELECT count(*) FROM platform.tenant_pool_generation WHERE company=?)",Integer.class,company,company,company,"tenant_"+company.toString().replace("-",""),pattern,company,company)!=0)return false;
        }
        for(UUID account:journal.accounts())if(jdbc.queryForObject("SELECT count(*) FROM platform.accounts WHERE id=?",Integer.class,account)!=0)return false;
        return true;
    }
    private static String sqlState(Throwable error){for(Throwable e=error;e!=null;e=e.getCause())if(e instanceof java.sql.SQLException sql)return sql.getSQLState();return null;}
    private static String fingerprint(Phase07ProvisioningFixture f){return f.jdbc.queryForObject("SELECT platform.central_history_fingerprint()||':'||billing.central_history_fingerprint()",String.class);}
    private static int version(Phase07ProvisioningFixture f,UUID company,String version)throws Exception{
        try(var c=f.f.harness.getConnection();var q=c.prepareStatement("SELECT tenant_admission.test_erp_core_history_count(?,?)")){
            f.f.verify(c);q.setObject(1,company);q.setString(2,version);
            try(var rows=q.executeQuery()){assertTrue(rows.next());return rows.getInt(1);}
        }
    }
    private static String financial(Phase07ProvisioningFixture f,UUID company){
        String sql="SELECT encode(sha256(convert_to(jsonb_build_array("
            +"(SELECT jsonb_agg(to_jsonb(e) ORDER BY e.id) FROM billing.provisioning_outbox e JOIN billing.subscriptions s ON s.id=e.subscription_id WHERE s.company_id=?),"
            +"(SELECT jsonb_agg(to_jsonb(p) ORDER BY p.id) FROM billing.subscription_periods p WHERE p.company_id=?),"
            +"(SELECT jsonb_agg(to_jsonb(s) ORDER BY s.id) FROM billing.subscriptions s WHERE s.company_id=?),"
            +"(SELECT jsonb_agg(to_jsonb(o) ORDER BY o.id) FROM billing.orders o WHERE o.company_id=?),"
            +"(SELECT jsonb_agg(to_jsonb(a) ORDER BY a.id) FROM billing.payment_attempts a JOIN billing.orders o ON o.id=a.order_id WHERE o.company_id=?),"
            +"(SELECT jsonb_agg(to_jsonb(t) ORDER BY t.id) FROM billing.payment_transactions t JOIN billing.orders o ON o.id=t.order_id WHERE o.company_id=?)"
            +")::text,'UTF8')),'hex')";
        return f.jdbc.queryForObject(sql,String.class,company,company,company,company,company,company);
    }
    private static void checkRuntime(Phase07ProvisioningFixture f,UUID company,long generation)throws Exception {
        String role="hich_t_r_"+company.toString().replace("-","")+"_g"+generation;
        assertEquals(Boolean.TRUE,f.jdbc.queryForObject("SELECT has_table_privilege(?,(SELECT c.oid FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relname='erp_core_readiness'),'SELECT') AND has_function_privilege(?,'tenant_admission.authorize_erp_core_operation(text,text)','EXECUTE') AND NOT has_schema_privilege(?,'platform','USAGE') AND NOT has_function_privilege(?,'tenant_admission.authorize_erp_core_operation(text,text)','EXECUTE WITH GRANT OPTION')",Boolean.class,role,"tenant_"+company.toString().replace("-",""),role,role,role));
        var envelope=f.f.repository.active(new com.saaserp.erp.shared.tenant.domain.TenantId(company)).orElseThrow();
        try(var secret=f.f.runtimeCipher.open(envelope,envelope.binding())) {
            char[] password=secret.copy();
            try(var connection=java.sql.DriverManager.getConnection(f.f.url,role,new String(password))){
                f.f.verify(connection);
                try(var q=connection.prepareStatement("SELECT manifest_version=1 AND resource_digest=? FROM tenant_"+company.toString().replace("-","")+".erp_core_readiness WHERE singleton")){
                    q.setString(1,com.saaserp.erp.platform.tenancy.infrastructure.TenantCoreManifest.digest());try(var rows=q.executeQuery()){assertTrue(rows.next());assertTrue(rows.getBoolean(1));assertFalse(rows.next());}
                }
            }finally{Arrays.fill(password,'\0');}
        }
    }
}
