package com.saaserp.erp.platform.tenancy.infrastructure;

import java.sql.*;
import java.time.*;
import java.util.*;
import javax.crypto.SecretKey;
import com.zaxxer.hikari.HikariDataSource;
import com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.domain.TenantId;
import com.saaserp.erp.shared.tenant.infrastructure.credential.*;
import com.saaserp.erp.shared.tenant.infrastructure.credential.JdbcTenantCredentialControl.AuthenticatedTransport;

/** Actual consumer session and narrow issuer capabilities. No central migrator credential is accepted. */
public final class JdbcTenantProvisioningStore implements TenantProvisioningStore, com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeStore, AutoCloseable {
    public static final String ISSUER_INIT = "SET idle_session_timeout='15s'; SET statement_timeout='15s'; SET transaction_timeout='15s'";
    private record Assignment(Attempt attempt, UUID migrationJob, UUID runtimeJob, String digest) { }
    @FunctionalInterface private interface Read<T> { T apply(ResultSet rows) throws Exception; }
    private final HikariDataSource consumerPool, issuer;
    private final AuthenticatedTransport transport;
    private final JdbcTenantCredentialControl credentials;
    private final JdbcCredentialKeys.Material runtimeKeys, migrationKeys;
    private final TenantMigrationExecutor executor;
    private final boolean core;
    private final UUID worker = UUID.randomUUID();
    private final Map<UUID,Assignment> assignments = new HashMap<>();
    private Connection consumer;
    private long operationDeadline=Long.MAX_VALUE;

    public JdbcTenantProvisioningStore(HikariDataSource consumer, HikariDataSource issuer,
            JdbcCredentialKeys.Material runtimeKeys, JdbcCredentialKeys.Material migrationKeys,
            TenantMigrationExecutor.Connector connector) {
        this(consumer,issuer,runtimeKeys,migrationKeys,connector,c -> verified(issuer,c),c -> verified(consumer,c));
    }
    public JdbcTenantProvisioningStore(HikariDataSource consumer, HikariDataSource issuer,
            JdbcCredentialKeys.Material runtimeKeys, JdbcCredentialKeys.Material migrationKeys,
            TenantMigrationExecutor.Connector connector,boolean core) {
        this(consumer,issuer,runtimeKeys,migrationKeys,connector,c -> verified(issuer,c),c -> verified(consumer,c),core);
    }
    public JdbcTenantProvisioningStore(HikariDataSource consumer, HikariDataSource issuer,
            JdbcCredentialKeys.Material runtimeKeys, JdbcCredentialKeys.Material migrationKeys,
            TenantMigrationExecutor.Connector connector, AuthenticatedTransport issuerTransport, AuthenticatedTransport consumerTransport) {
        this(consumer,issuer,runtimeKeys,migrationKeys,connector,issuerTransport,consumerTransport,false);
    }
    public JdbcTenantProvisioningStore(HikariDataSource consumer, HikariDataSource issuer,
            JdbcCredentialKeys.Material runtimeKeys, JdbcCredentialKeys.Material migrationKeys,
            TenantMigrationExecutor.Connector connector, AuthenticatedTransport issuerTransport, AuthenticatedTransport consumerTransport,boolean core) {
        bounded(consumer); bounded(issuer);
        if(!ISSUER_INIT.equals(issuer.getConnectionInitSql()))throw new IllegalArgumentException("Bounded issuer session lifetime required");
        this.consumerPool=consumer; this.issuer=issuer;this.transport=Objects.requireNonNull(issuerTransport);
        this.runtimeKeys=Objects.requireNonNull(runtimeKeys);this.migrationKeys=Objects.requireNonNull(migrationKeys);
        this.core=core;credentials=new JdbcTenantCredentialControl(issuer,issuerTransport);executor=new TenantMigrationExecutor(connector,core);
        try {
            if(core)try(var check=issuer.getConnection()){issuerTransport.verify(check);TenantCoreManifest.requirePrerequisites(check);}
            maintenance(); this.consumer=consumer.getConnection(); consumerTransport.verify(this.consumer);
            if(!this.consumer.getAutoCommit()) throw rejected();
            this.consumer.setNetworkTimeout(Runnable::run,2000);
            try(var q=this.consumer.createStatement()){q.execute("SET statement_timeout='2s'; SET lock_timeout='1s'; SET idle_session_timeout='45s'");}
            consumerQuery("SELECT platform.attach_tenant_worker(?)",r -> null,worker);
        } catch(Exception failure) { close();throw rejected(); }
    }
    @Override public Optional<Claim> claim() {
        maintenance();
        return consumerQuery("SELECT * FROM billing.claim_tenant_work(?)",r -> r.next()?Optional.of(new Claim(r.getObject(1,UUID.class),r.getObject(2,UUID.class))):Optional.empty(),worker);
    }
    @Override public Optional<Finalization> receipt(Claim claim) {
        return query("SELECT billing.read_tenant_activation_receipt(?,?)",r -> {r.next();String value=r.getString(1);return value==null?Optional.empty():Optional.of(Finalization.valueOf(value));},claim.event(),claim.token());
    }
    @Override public boolean fencePrevious(Claim claim) {
        var attempts=new LinkedHashSet<UUID>();
        var jobs=query("SELECT * FROM provisioning_security.attempt_jobs(?,?)",r -> {
            var result=new ArrayList<UUID>();while(r.next()){attempts.add(r.getObject("attempt_id",UUID.class));result.add(r.getObject("job_id",UUID.class));}return result;
        },claim.event(),claim.token());
        for(UUID job:jobs) revoke(job);
        for(UUID attempt:attempts) if(!query("SELECT provisioning_security.confirm_fenced_attempt(?)",r -> r.next()&&r.getBoolean(1),attempt))return false;
        return true;
    }
    @Override public Attempt prepare(Claim claim) {
        if(query("SELECT platform.tenant_claim_quarantined(?,?)",r -> r.next()&&r.getBoolean(1),claim.event(),claim.token())){retry(claim);throw new ClaimQuarantined();}
        var assignment=query("SELECT * FROM provisioning_security.prepare_tenant_attempt(?,?)",r -> {
            if(!r.next())throw rejected();
            var attempt=new Attempt(claim,r.getObject("id",UUID.class),r.getLong("generation"));
            String digest=r.getString("manifest_digest");if(!TenantProvisioningManifest.DIGEST.equals(digest))throw rejected();
            return new Assignment(attempt,r.getObject("migration_job",UUID.class),r.getObject("runtime_job",UUID.class),digest);
        },claim.event(),claim.token());
        assignments.put(assignment.attempt.id(),assignment);
        stage(assignment.runtimeJob,CredentialBinding.Purpose.RUNTIME);
        return assignment.attempt;
    }
    @Override public Progress reconcile(Attempt attempt) {
        assigned(attempt);
        var progress=query("SELECT provisioning_security.inspect_tenant_attempt(?)",r -> {if(!r.next())throw rejected();return Progress.valueOf(r.getString(1));},attempt.id());
        if(core&&progress==Progress.MIGRATED&&!query("SELECT platform.erp_core_attempt_ready(?)",r->r.next()&&r.getBoolean(1),attempt.id()))return Progress.RESUMABLE;
        return progress;
    }
    @Override public void migrate(Attempt attempt,Duration minimumLease,Duration maximumStep) {
        if(!Duration.ofSeconds(20).equals(minimumLease)||!Duration.ofSeconds(15).equals(maximumStep))throw rejected();
        operationDeadline=System.nanoTime()+maximumStep.toNanos();
        try {
        if(core)query("SELECT platform.invalidate_erp_core_attempt(?)",r -> null,attempt.id());
        query("SELECT platform.start_tenant_migration_step(?,?)",r -> null,attempt.id(),remainingMillis());
        var a=assigned(attempt);stage(a.migrationJob,CredentialBinding.Purpose.MIGRATION);
        control(() -> boundedCredentials().activate(a.migrationJob));
        query("SELECT provisioning_security.configure_migration_step(?)",r -> null,attempt.id());
        var encrypted=query("SELECT * FROM provisioning_security.load_migration_credential(?)",r -> {
            if(!r.next()||!"ACTIVE".equals(r.getString("state")))throw rejected();
            var binding=new CredentialBinding(new TenantId(r.getObject("company_id",UUID.class)),database(),CredentialBinding.Purpose.MIGRATION,r.getLong("generation"),r.getTimestamp("expires_at").toInstant());
            return new EncryptedCredential(binding,r.getString("key_version"),r.getBytes("nonce"),r.getBytes("ciphertext"));
        },a.migrationJob);
        var cipher=cipher(a.migrationJob,CredentialBinding.Purpose.MIGRATION);
        try(var secret=cipher.open(encrypted,encrypted.binding())) { executor.execute(attempt.id(),encrypted.binding(),secret,maximumStep,operationDeadline); }
        } finally {operationDeadline=Long.MAX_VALUE;}
    }
    @Override public boolean fenceMigration(Attempt attempt) { revoke(assigned(attempt).migrationJob);return true; }
    @Override public Finalization finalizeAtomically(Attempt attempt) {
        assigned(attempt);
        var answer=query("SELECT billing.finalize_tenant_activation(?)",r -> {if(!r.next())throw rejected();return Finalization.valueOf(r.getString(1));},attempt.id());
        maintenance();return answer;
    }
    @Override public void quarantine(Attempt attempt) {
        var a=assigned(attempt);query("SELECT platform.quarantine_tenant_attempt(?)",r -> null,attempt.id());revoke(a.migrationJob);revoke(a.runtimeJob);
    }
    @Override public void retry(Claim claim) { consumerQuery("SELECT billing.retry_tenant_work(?,?,?)",r -> null,claim.event(),claim.token(),worker); }
    public void maintenance() {
        var jobs=query("SELECT * FROM provisioning_security.maintenance_jobs()",r -> {var result=new ArrayList<UUID>();while(r.next())result.add(r.getObject(1,UUID.class));return result;});
        for(UUID job:jobs)revoke(job);
        query("SELECT provisioning_security.reap_tenant_workers()",r -> null);
        UUID renewal=query("SELECT provisioning_security.prepare_runtime_renewal()",r -> {r.next();return r.getObject(1,UUID.class);});
        if(renewal!=null){stage(renewal,CredentialBinding.Purpose.RUNTIME);query("SELECT provisioning_security.finalize_runtime_renewal(?)",r -> null,renewal);}
    }
    private void stage(UUID job,CredentialBinding.Purpose purpose) {
        var state=control(() -> boundedCredentials().state(job));
        if(state==JdbcTenantCredentialControl.State.STAGED || state==JdbcTenantCredentialControl.State.ACTIVE)return;
        if(state!=JdbcTenantCredentialControl.State.APPROVED)throw rejected();
        var binding=control(() -> boundedCredentials().binding(job));if(binding.purpose()!=purpose)throw rejected();
        var issued=new TenantCredentialIssuer(cipher(job,purpose)).issue(binding);
        control(() -> boundedCredentials().stage(job,issued));
    }
    private void revoke(UUID job) {
        var state=control(() -> boundedCredentials().state(job));
        if(state==JdbcTenantCredentialControl.State.APPROVED)query("SELECT provisioning_security.close_unstaged_job(?)",r -> null,job);
        else if(state!=JdbcTenantCredentialControl.State.REVOKED && control(() -> boundedCredentials().revoke(job))!=JdbcTenantCredentialControl.State.REVOKED)throw rejected();
    }
    private TenantCredentialCipher cipher(UUID job,CredentialBinding.Purpose purpose) {
        return cipher(job,purpose,false);
    }
    private TenantCredentialCipher cipher(UUID job,CredentialBinding.Purpose purpose,boolean independentUpgrade) {
        var material=purpose==CredentialBinding.Purpose.RUNTIME?runtimeKeys:migrationKeys;
        CredentialKeys keys=new CredentialKeys(){
            public String database(){return JdbcTenantProvisioningStore.this.database();}
            public CredentialBinding.Purpose purpose(){return purpose;}
            public String activeVersion(){return material.activeVersion();}
            public SecretKey resolve(String version){return material.resolve(version);}
            public byte[] reserveNonce(String version){return query(independentUpgrade?"SELECT platform.reserve_erp_core_nonce(?,?)":"SELECT platform.reserve_provisioning_nonce(?,?)",r -> {if(!r.next())throw rejected();byte[] nonce=r.getBytes(1);if(nonce==null||nonce.length!=12)throw rejected();return nonce;},job,version);}
        };
        return new TenantCredentialCipher(keys,Clock.systemUTC());
    }

    @Override public Optional<com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeStore.UpgradeClaim> claimUpgrade() {
        if(!core)throw rejected();
        return consumerQuery("SELECT * FROM platform.claim_erp_core_upgrade(?)",rows->rows.next()?Optional.of(new com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeStore.UpgradeClaim(
                rows.getObject("id",UUID.class),rows.getObject("token",UUID.class),rows.getObject("credential_job",UUID.class),rows.getBoolean("exhausted"))):Optional.empty(),worker);
    }
    @Override public Optional<String> upgradeReceipt(com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeStore.UpgradeClaim claim) {
        return query("SELECT platform.erp_core_upgrade_receipt(?,?)",r->{if(!r.next())throw rejected();return Optional.ofNullable(r.getString(1));},claim.job(),claim.token());
    }
    @Override public void fenceUpgrade(com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeStore.UpgradeClaim claim,UUID credential){
        if(control(()->boundedCredentials().state(credential))==JdbcTenantCredentialControl.State.APPROVED) {
            // The existing fixed inspection capability fences only its token-bound unstaged job before inspection.
            inspectUpgrade(claim);
            if(control(()->boundedCredentials().state(credential))!=JdbcTenantCredentialControl.State.REVOKED)throw rejected();
        } else revoke(credential);
    }
    @Override public com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeStore.UpgradeProgress inspectUpgrade(com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeStore.UpgradeClaim claim) {
        return query("SELECT provisioning_security.inspect_core_upgrade(?,?)",r->{if(!r.next())throw rejected();return com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeStore.UpgradeProgress.valueOf(r.getString(1));},claim.job(),claim.token());
    }
    @Override public UUID prepareUpgrade(com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeStore.UpgradeClaim claim) {
        return query("SELECT provisioning_security.prepare_core_upgrade(?,?)",r->{if(!r.next()||r.getObject(1)==null)throw rejected();return r.getObject(1,UUID.class);},claim.job(),claim.token());
    }
    @Override public void migrateUpgrade(com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeStore.UpgradeClaim claim,UUID credential) {
        operationDeadline=System.nanoTime()+Duration.ofSeconds(15).toNanos();
        try {
            UUID assigned=query("SELECT platform.start_erp_core_upgrade(?,?,?)",r->{if(!r.next())throw rejected();return r.getObject(1,UUID.class);},claim.job(),claim.token(),remainingMillis());
            if(!credential.equals(assigned))throw rejected();
            var binding=control(()->boundedCredentials().binding(credential));
            if(binding.purpose()!=CredentialBinding.Purpose.MIGRATION)throw rejected();
            var cipher=cipher(credential,CredentialBinding.Purpose.MIGRATION,true);
            var state=control(()->boundedCredentials().state(credential));
            if(state!=JdbcTenantCredentialControl.State.APPROVED)throw rejected();
            var issued=new TenantCredentialIssuer(cipher).issue(binding);
            control(()->boundedCredentials().stage(credential,issued));control(()->boundedCredentials().activate(credential));
            query("SELECT provisioning_security.configure_core_upgrade(?,?)",r->null,claim.job(),claim.token());
            var encrypted=query("SELECT * FROM provisioning_security.load_migration_credential(?)",r->{
                if(!r.next()||!"ACTIVE".equals(r.getString("state")))throw rejected();
                var actual=new CredentialBinding(new TenantId(r.getObject("company_id",UUID.class)),database(),CredentialBinding.Purpose.MIGRATION,r.getLong("generation"),r.getTimestamp("expires_at").toInstant());
                if(!binding.equals(actual))throw rejected();
                return new EncryptedCredential(actual,r.getString("key_version"),r.getBytes("nonce"),r.getBytes("ciphertext"));
            },credential);
            try(var secret=cipher.open(encrypted,binding)){executor.execute(claim.job(),binding,secret,Duration.ofSeconds(15),operationDeadline);}
        }finally{operationDeadline=Long.MAX_VALUE;}
    }
    @Override public void finishUpgrade(com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeStore.UpgradeClaim claim,String outcome) {
        if(!Set.of("COMPLETED","QUARANTINED","RETRY").contains(outcome))throw rejected();
        query("SELECT provisioning_security.finish_core_upgrade(?,?,?)",r->null,claim.job(),claim.token(),outcome);
    }
    private String database(){String url=issuer.getJdbcUrl();var p=org.postgresql.Driver.parseURL(url,issuer.getDataSourceProperties());if(p==null)throw rejected();return p.getProperty("PGDBNAME");}
    private Assignment assigned(Attempt attempt){var a=assignments.get(attempt.id());if(a==null||!a.attempt.equals(attempt))throw rejected();return a;}
    private JdbcTenantCredentialControl boundedCredentials(){return credentials.boundedUntil(operationDeadline);}
    private int remainingMillis(){long left=operationDeadline==Long.MAX_VALUE?15000:(operationDeadline-System.nanoTime())/1_000_000;if(left<1)throw rejected();return (int)Math.min(15000,left);}
    private <T>T control(java.util.function.Supplier<T> action){try{return action.get();}finally{issuer.getHikariPoolMXBean().softEvictConnections();}}
    private <T>T query(String sql,Read<T> read,Object... args) {
        try(var c=issuer.getConnection()){
            try {
                if(!c.getAutoCommit() || c.unwrap(org.postgresql.core.BaseConnection.class).getTransactionState()!=org.postgresql.core.TransactionState.IDLE)throw rejected();c.setNetworkTimeout(Runnable::run,remainingMillis());transport.verify(c);
                try(var q=c.createStatement()){q.execute("SET statement_timeout='"+remainingMillis()+"ms'; SET lock_timeout='1s'; SET transaction_timeout='"+remainingMillis()+"ms'; SET idle_session_timeout='15s'");}
                try(var q=c.prepareStatement(sql)){q.setQueryTimeout(Math.max(1,(remainingMillis()+999)/1000));if(sql.equals("SELECT platform.start_tenant_migration_step(?,?)"))args[1]=remainingMillis();for(int i=0;i<args.length;i++)q.setObject(i+1,args[i]);try(var r=q.executeQuery()){return read.apply(r);}}
            }finally{issuer.getHikariPoolMXBean().softEvictConnections();}
        }catch(Exception failure){throw databaseRejected(failure,sql);}
    }
    private <T>T consumerQuery(String sql,Read<T> read,Object... args){
        try(var q=consumer.prepareStatement(sql)){q.setQueryTimeout(2);for(int i=0;i<args.length;i++)q.setObject(i+1,args[i]);try(var r=q.executeQuery()){return read.apply(r);}}
        catch(Exception failure){throw databaseRejected(failure,sql);}
    }
    private static void bounded(HikariDataSource source){if(source==null||source.getMaximumPoolSize()!=1||source.getMinimumIdle()!=0||source.getConnectionTimeout()<250||source.getConnectionTimeout()>2000)throw new IllegalArgumentException("One bounded service connection required");}
    private static void verified(HikariDataSource source,Connection c)throws SQLException{
        var p=org.postgresql.Driver.parseURL(source.getJdbcUrl(),source.getDataSourceProperties());
        if(p==null||!"verify-full".equals(p.getProperty("sslmode"))||p.containsKey("sslfactory")||p.containsKey("sslhostnameverifier"))throw new SQLException();
        try(var q=c.createStatement();var r=q.executeQuery("SELECT ssl FROM pg_stat_ssl WHERE pid=pg_backend_pid()")){if(!r.next()||!r.getBoolean(1))throw new SQLException();}
    }
    @Override public void close(){
        if(consumer!=null){try{consumer.close();}catch(SQLException ignored){}consumer=null;}
        if(consumerPool.getHikariPoolMXBean()!=null)consumerPool.getHikariPoolMXBean().softEvictConnections();
        try{query("SELECT provisioning_security.reap_tenant_workers()",r -> null);}catch(RuntimeException unavailable){/* Retain capacity until authoritative cleanup. */}
    }
    private static IllegalStateException databaseRejected(Exception failure,String sql){
        String state=failure instanceof SQLException database?database.getSQLState():null;
        if(state==null||!state.matches("[0-9A-Z]{5}"))state="unavailable";
        var operation=java.util.regex.Pattern.compile("([a-z_]+[.][a-z_]+)[(]").matcher(sql);
        String detail="Provisioning database authority unavailable; sqlState="+state+"; operation="+(operation.find()?operation.group(1):"control")+"; reconcile before retry";
        System.getLogger(JdbcTenantProvisioningStore.class.getName()).log(System.Logger.Level.WARNING,detail);
        return new IllegalStateException(detail);
    }
    private static IllegalStateException rejected(){return new IllegalStateException("Provisioning database authority unavailable; reconcile before retry");}
    @Override public String toString(){return "JdbcTenantProvisioningStore[REDACTED]";}
}
