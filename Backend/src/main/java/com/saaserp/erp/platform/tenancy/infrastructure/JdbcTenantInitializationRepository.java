package com.saaserp.erp.platform.tenancy.infrastructure;

import java.sql.*;
import java.time.Duration;
import java.util.*;
import javax.sql.DataSource;
import com.zaxxer.hikari.HikariDataSource;
import com.saaserp.erp.platform.tenancy.application.TenantInitializationRepository;
import com.saaserp.erp.platform.tenancy.domain.TenantFoundationState;
import com.saaserp.erp.platform.tenancy.domain.TenantProductState;
import com.saaserp.erp.shared.tenant.domain.TenantId;
import com.saaserp.erp.shared.tenant.domain.TenantSchemaIdentifier;
import com.saaserp.erp.shared.tenant.infrastructure.credential.JdbcTenantCredentialControl.AuthenticatedTransport;

/** Explicit non-HTTP assembly; follows the accepted bounded issuer/verified transport contract. */
public final class JdbcTenantInitializationRepository implements TenantInitializationRepository {
    private final HikariDataSource issuer;
    private final AuthenticatedTransport transport;
    public JdbcTenantInitializationRepository(DataSource issuer) { this(issuer, c -> verifiedTls(issuer, c)); }
    public JdbcTenantInitializationRepository(DataSource source, AuthenticatedTransport transport) {
        if (!(source instanceof HikariDataSource bounded) || bounded.getMaximumPoolSize()<1 || bounded.getMaximumPoolSize()>2
                || bounded.getMinimumIdle()!=0 || bounded.getConnectionTimeout()<250 || bounded.getConnectionTimeout()>2000) {
            throw new IllegalArgumentException("Bounded issuer datasource required");
        }
        issuer=bounded; this.transport=Objects.requireNonNull(transport);
    }
    @Override public Reservation reserve(UUID event, UUID claim, UUID correlation) {
        return execute(event, claim, correlation, "SELECT * FROM platform.reserve_tenant_resource(?,?,?)", row -> {
            var tenant = new TenantId(row.getObject("company_id", UUID.class));
            if (!TenantSchemaIdentifier.from(tenant).value().equals(row.getString("schema_name"))) throw rejected();
            return new Reservation(tenant, row.getObject("foundation_job", UUID.class), row.getLong("generation"),
                    TenantFoundationState.valueOf(row.getString("foundation_state")),
                    TenantProductState.valueOf(row.getString("resource_state")), row.getString("manifest_digest"));
        });
    }
    @Override public TenantFoundationState initialize(UUID event, UUID claim, UUID correlation) {
        return execute(event, claim, correlation, "SELECT provisioning_security.initialize_tenant_foundation(?,?,?)",
                row -> TenantFoundationState.valueOf(row.getString(1)));
    }
    @FunctionalInterface private interface Result<T> { T read(ResultSet row) throws SQLException; }
    private <T> T execute(UUID event, UUID claim, UUID correlation, String sql, Result<T> result) {
        if (event==null || claim==null || correlation==null) throw new IllegalArgumentException("Verified event claim and correlation required");
        TenantMigrationManifest.verify();
        long deadline=System.nanoTime()+Duration.ofSeconds(15).toNanos();
        try (var c=issuer.getConnection()) {
            if (!c.getAutoCommit()) throw rejected();
            c.setNetworkTimeout(Runnable::run, remaining(deadline)); transport.verify(c);
            try (var timeout=c.prepareStatement("SELECT set_config('statement_timeout',?,false)")) {
                timeout.setString(1,remaining(deadline)+"ms"); timeout.execute();
            }
            try (var q=c.prepareStatement(sql)) {
                q.setQueryTimeout(Math.max(1,(remaining(deadline)+999)/1000));
                q.setObject(1,event); q.setObject(2,claim); q.setObject(3,correlation);
                try (var row=q.executeQuery()) { if (!row.next()) throw rejected(); return result.read(row); }
            }
        } catch (Exception failure) { throw rejected(); }
    }
    private static int remaining(long deadline) throws SQLException {
        long left=deadline-System.nanoTime(); if(left<=0) throw new SQLException("Tenant initialization deadline expired");
        return (int)Math.max(1,left/1_000_000);
    }
    private static void verifiedTls(DataSource source, Connection connection) throws SQLException {
        var pool=(HikariDataSource)source; var p=pool.getDataSourceProperties(); String url=pool.getJdbcUrl();
        Properties effective=url==null?p:org.postgresql.Driver.parseURL(url,p);
        if (effective==null || !"verify-full".equals(effective.getProperty("sslmode"))
                || effective.getProperty("sslfactory")!=null || effective.getProperty("sslhostnameverifier")!=null) throw new SQLException();
        try(var q=connection.createStatement();var r=q.executeQuery("SELECT ssl FROM pg_stat_ssl WHERE pid=pg_backend_pid()")) {
            if(!r.next()||!r.getBoolean(1)) throw new SQLException();
        }
    }
    private static IllegalStateException rejected() { return new IllegalStateException("Tenant initialization rejected; reconcile authoritative state before retry"); }
    @Override public String toString() { return "JdbcTenantInitializationRepository[REDACTED]"; }
}
