package com.saaserp.erp.shared.tenant.infrastructure.pool;

import com.saaserp.erp.shared.tenant.application.credential.CredentialBinding;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;

/** Deployment-wide durable admission. No TTL-based capacity reuse before confirmed quiescence. */
public interface TenantConnectionAdmission {
    Queue enterQueue(Duration remaining) throws SQLException;
    interface Queue extends AutoCloseable { @Override void close() throws SQLException; }
    Generation reserveGeneration(CredentialBinding binding, Duration remaining) throws SQLException;
    record Reclaim(CredentialBinding binding,int maximum) {
        public Reclaim { if(binding==null||maximum<1||maximum>8)throw new IllegalArgumentException(); }
    }
    default boolean supportsIdleReclamation(){return false;}
    default java.util.Optional<Reclaim> nextIdleReclaim()throws SQLException{return java.util.Optional.empty();}
    interface Generation {
        Physical reservePhysical(Duration remaining) throws SQLException;
        /** True only after every physical reservation is confirmed closed, including creating/draining. */
        boolean releaseIfQuiescent() throws SQLException;
    }
    interface Physical {
        /** Claim this already server-bound physical token for an idle eviction. */
        default boolean claimIdle()throws SQLException{return false;}
        /** Server-side bind derives the authenticated backend; no client-provided PID trust. */
        void bind(Connection connection) throws SQLException;
        /** Never frees an unconfirmed live backend or silently expires an orphan. */
        void releaseAfterClose() throws SQLException;
    }
}
