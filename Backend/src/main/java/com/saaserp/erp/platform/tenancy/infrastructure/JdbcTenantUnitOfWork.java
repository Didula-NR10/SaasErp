package com.saaserp.erp.platform.tenancy.infrastructure;

import java.util.Objects;
import java.util.function.Supplier;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.shared.tenant.application.TenantUnitOfWork;
import com.saaserp.erp.shared.tenant.infrastructure.persistence.JdbcTenantTransaction;
import org.springframework.security.access.AccessDeniedException;

/** Shares the existing admission/provider graph and its actual PostgreSQL commit fence. */
public final class JdbcTenantUnitOfWork implements TenantUnitOfWork {
    private final JdbcTenantResourceQueries queries;
    private final JdbcTenantTransaction transactions;
    private final Supplier<SessionGrant> principal;

    public JdbcTenantUnitOfWork(JdbcTenantResourceQueries queries, JdbcTenantTransaction transactions,
            Supplier<SessionGrant> principal) {
        this.queries = Objects.requireNonNull(queries);
        this.transactions = Objects.requireNonNull(transactions);
        this.principal = Objects.requireNonNull(principal);
    }

    @Override public <T> T execute(Operation operation, Work<T> work) {
        Objects.requireNonNull(operation);
        Objects.requireNonNull(work);
        transactions.requireInactive();
        SessionGrant actor = principal.get();
        if (actor == null) throw rejected();
        return queries.execute(actor, operation.product(), operation.permission(), (connection, schema) -> {
            // The schema was derived from the fenced authenticated company, never an API parameter.
            try (var path = connection.prepareStatement("SELECT pg_catalog.set_config('search_path', ?, true)")) {
                path.setString(1, schema + ",pg_catalog");
                path.execute();
            }
            try (var query = connection.prepareStatement("SELECT tenant_admission.authorize_erp_core_operation(?,?)")) {
                query.setString(1, operation.feature());
                query.setString(2, TenantCoreManifest.digest());
                try (var rows = query.executeQuery()) {
                    if (!rows.next() || !rows.getBoolean(1)) throw rejected();
                }
            }
            try (var query = connection.prepareStatement("SELECT current_schema() = ?, manifest_version = 1 AND resource_digest = ? FROM erp_core_readiness WHERE singleton")) {
                query.setString(1, schema);
                query.setString(2, TenantCoreManifest.digest());
                try (var rows = query.executeQuery()) {
                    if (!rows.next() || !rows.getBoolean(1) || !rows.getBoolean(2) || rows.next()) throw rejected();
                }
            }
            try (var scope = transactions.bind(connection)) { return work.run(); }
        });
    }

    private static AccessDeniedException rejected() { return new AccessDeniedException("ERP core authority unavailable"); }
}
