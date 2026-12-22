package com.saaserp.erp.shared.tenant.infrastructure.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;

/** Infrastructure-only connection enlistment. Never injected into API/application/domain classes. */
public final class JdbcTenantTransaction {
    private final ThreadLocal<Connection> current = new ThreadLocal<>();

    public void requireInactive() {
        if (current.get() != null) throw new IllegalStateException("Nested tenant transaction rejected");
    }

    public Scope bind(Connection connection) throws SQLException {
        requireInactive();
        Objects.requireNonNull(connection);
        if (connection.isClosed() || connection.getAutoCommit()) {
            throw new IllegalStateException("Active tenant transaction required");
        }
        var scope = new Scope(connection, Thread.currentThread());
        current.set(connection);
        return scope;
    }

    public Connection connection() {
        Connection connection = current.get();
        if (connection == null) throw new IllegalStateException("Tenant transaction required");
        return connection;
    }

    public final class Scope implements AutoCloseable {
        private final Connection connection;
        private final Thread owner;
        private boolean closed;
        private Scope(Connection connection, Thread owner) { this.connection = connection; this.owner = owner; }
        @Override public void close() {
            if (Thread.currentThread() != owner) throw new IllegalStateException("Tenant transaction owner required");
            if (closed) return;
            if (current.get() != connection) throw new IllegalStateException("Tenant transaction scope changed");
            current.remove();
            closed = true;
        }
    }
}
