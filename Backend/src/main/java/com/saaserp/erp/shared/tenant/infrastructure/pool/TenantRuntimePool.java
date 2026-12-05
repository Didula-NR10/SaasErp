package com.saaserp.erp.shared.tenant.infrastructure.pool;

import java.sql.Connection;
import java.sql.SQLException;
import com.saaserp.erp.shared.tenant.application.credential.*;

/** Only runtime-purpose pools can be returned; implementations pin role/database/generation. */
public interface TenantRuntimePool extends AutoCloseable {
    Connection acquire() throws SQLException;
    void release(Connection connection) throws SQLException;
    void invalidate(Connection connection);
    void retire();
    boolean quiescent();
    @Override void close();
    interface Factory {
        TenantRuntimePool create(EncryptedCredential credential, TenantConnectionAdmission.Generation admission) throws SQLException;
    }
}
