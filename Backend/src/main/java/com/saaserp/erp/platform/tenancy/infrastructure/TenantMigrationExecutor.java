package com.saaserp.erp.platform.tenancy.infrastructure;

import java.sql.*;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import com.saaserp.erp.shared.tenant.application.credential.CredentialBinding;
import com.saaserp.erp.shared.tenant.application.credential.CredentialSecret;
import com.saaserp.erp.shared.tenant.domain.TenantSchemaIdentifier;

/** One actual job-login connection. Server transaction limits and a whole-operation watchdog bound work. */
public final class TenantMigrationExecutor {
    @FunctionalInterface public interface Connector { Connection open(CredentialBinding binding, char[] password) throws SQLException; }
    private final Connector connector;
    private final boolean core;
    public TenantMigrationExecutor(Connector connector) { this(connector,false); }
    public TenantMigrationExecutor(Connector connector,boolean core) { this.connector = java.util.Objects.requireNonNull(connector);this.core=core; }
    public void execute(UUID attempt, CredentialBinding binding, CredentialSecret secret, Duration maximumStep) {
        execute(attempt,binding,secret,maximumStep,System.nanoTime()+maximumStep.toNanos());
    }
    public void execute(UUID attempt, CredentialBinding binding, CredentialSecret secret, Duration maximumStep,long wholeDeadline) {
        if (binding.purpose() != CredentialBinding.Purpose.MIGRATION || !Duration.ofSeconds(15).equals(maximumStep)) throw rejected();
        TenantProvisioningManifest.verify();
        long deadline = Math.min(wholeDeadline,System.nanoTime() + maximumStep.toNanos());
        try (var watchdog = new MigrationDeadline(deadline)) {
        char[] password = secret.copy();
        try (var c = connector.open(binding, password)) {
            watchdog.executing.set(c);
            if (watchdog.expired.get() || !c.getAutoCommit()) throw rejected();
            c.setNetworkTimeout(Runnable::run, remaining(deadline));
            try (var q = c.prepareStatement("SELECT current_user=session_user AND current_user=?,current_database()=?")) {
                q.setString(1,binding.login()); q.setString(2,binding.database());
                try (var r=q.executeQuery()) { if(!r.next() || !r.getBoolean(1) || !r.getBoolean(2)) throw rejected(); }
            }
            try(var q=c.prepareStatement("SELECT tenant_admission.bind_provisioning_step(?)")) {
                q.setObject(1,attempt); q.setQueryTimeout(Math.max(1,remaining(deadline)/1000));
                try(var r=q.executeQuery()) { if(!r.next() || !r.getBoolean(1)) throw rejected(); }
            }
            String schema = TenantSchemaIdentifier.from(binding.tenant()).value();
            String owner = binding.login().replace("_m_","_o_").replaceFirst("_g[0-9]+$","");
            if(!owner.matches("hich_[dt]_o_[0-9a-f]{32}")) throw rejected();
            try(var q=c.prepareStatement("SELECT pg_catalog.set_config('role',?,false)")) { q.setString(1,owner); q.execute(); }
            if(core)TenantCoreManifest.requirePrerequisites(c);
            var source = new SingleConnectionDataSource(c,true);
            var flyway = Flyway.configure().dataSource(source).locations(core?new String[]{TenantMigrationManifest.LOCATION,TenantCoreManifest.LOCATION}:new String[]{TenantMigrationManifest.LOCATION})
                    .schemas(schema).defaultSchema(schema).createSchemas(false).baselineOnMigrate(false)
                    .baselineVersion("0").baselineDescription("Verified tenant foundation")
                    .target(core?"3":"2").group(true).mixed(false).outOfOrder(false).cleanDisabled(true)
                    .validateOnMigrate(true).failOnMissingLocations(true).load();
            // Preparation independently verified marker-only or an approved partial history.
            boolean history;
            try(var q=c.prepareStatement("SELECT to_regclass(?) IS NOT NULL")) {
                q.setString(1,schema+".flyway_schema_history"); try(var r=q.executeQuery()){r.next();history=r.getBoolean(1);}
            }
            if(!history) flyway.baseline();
            remaining(deadline); flyway.migrate(); remaining(deadline); flyway.validate();
            if(flyway.info().pending().length!=0 || watchdog.expired.get()) throw rejected();
            if(core) {
                try(var query=c.prepareStatement("SELECT pg_catalog.set_config('search_path',?,false)")) {
                    query.setString(1,schema+",pg_catalog");query.execute();
                }
                try(var query=c.prepareStatement("INSERT INTO erp_core_readiness(singleton,manifest_version,resource_digest) VALUES(true,1,?) ON CONFLICT(singleton) DO NOTHING")) {
                    query.setString(1,TenantCoreManifest.digest());query.executeUpdate();
                }
                try(var query=c.prepareStatement("SELECT manifest_version=1 AND resource_digest=? FROM erp_core_readiness WHERE singleton")) {
                    query.setString(1,TenantCoreManifest.digest());try(var rows=query.executeQuery()){if(!rows.next()||!rows.getBoolean(1))throw rejected();}
                }
            }
            remaining(deadline);
        } catch(Exception failure) { throw rejected(); }
        finally {
            java.util.Arrays.fill(password,'\0');
        }
        }
    }
    private static final class MigrationDeadline implements AutoCloseable {
        private final ScheduledExecutorService executor;
        private final ScheduledFuture<?> timeout;
        private final java.util.concurrent.atomic.AtomicReference<Connection> executing = new java.util.concurrent.atomic.AtomicReference<>();
        private final java.util.concurrent.atomic.AtomicBoolean expired = new java.util.concurrent.atomic.AtomicBoolean();
        MigrationDeadline(long deadline) {
            executor=Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("tenant-migration-deadline").factory());
            try {
                timeout=executor.schedule(() -> {
                    expired.set(true);var connection=executing.get();
                    if(connection!=null)try{connection.abort(Runnable::run);}catch(SQLException ignored){/* Reconciliation must prove quiescence. */}
                },Math.max(0,deadline-System.nanoTime()),TimeUnit.NANOSECONDS);
            }catch(RuntimeException failure){executor.shutdownNow();throw failure;}
        }
        @Override public void close(){timeout.cancel(false);executor.shutdownNow();}
    }
    private static int remaining(long deadline) throws SQLException {
        long nanos=deadline-System.nanoTime(); if(nanos<=0)throw new SQLException("Tenant migration deadline expired");
        return (int)Math.max(1,nanos/1_000_000);
    }
    private static IllegalStateException rejected(){return new IllegalStateException("Tenant migration outcome requires authoritative reconciliation");}
}
