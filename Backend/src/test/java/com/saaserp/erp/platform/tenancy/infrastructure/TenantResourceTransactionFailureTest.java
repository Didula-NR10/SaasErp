package com.saaserp.erp.platform.tenancy.infrastructure;

import java.sql.*;
import java.util.UUID;
import java.time.Instant;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.shared.tenant.infrastructure.pool.BoundedTenantConnectionProvider;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.junit.jupiter.api.Assertions.*;

class TenantResourceTransactionFailureTest {
    @Test void errorRollsBackBeforeRestoringAutocommitAndReleasesConnection()throws Exception { check(false); }
    @Test void uncertainRollbackNeverRestoresAutocommitOrCommits()throws Exception { check(true); }
    private void check(boolean rollbackFails)throws Exception {
        var provider=mock(BoundedTenantConnectionProvider.class);
        var fence=mock(JdbcTenantOperationFence.class);
        var scope=mock(JdbcTenantOperationFence.Scope.class);
        var connection=mock(Connection.class);var query=mock(PreparedStatement.class);var row=mock(ResultSet.class);
        var grant=new SessionGrant(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"tenant.example.test",1,1,1,Instant.now(),false);
        when(fence.begin(eq(grant),anyString(),anyString())).thenReturn(scope);
        when(scope.token()).thenReturn(UUID.randomUUID());
        when(provider.getConnection(anyString())).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(query);when(query.executeQuery()).thenReturn(row);
        when(row.next()).thenReturn(true);when(row.getBoolean(1)).thenReturn(true);
        if(rollbackFails)doThrow(new SQLException("uncertain")).when(connection).rollback();
        try(var executor=new JdbcTenantResourceQueries(provider,fence)) {
            assertThrows(AssertionError.class,()->executor.execute(grant,"salon","erp.inventory.write",(c,s)->{throw new AssertionError("application failure");}));
            verify(connection).rollback();verify(connection,never()).commit();
            if(rollbackFails){verify(connection,never()).setAutoCommit(true);verify(connection,atLeastOnce()).abort(any());}
            else {var order=inOrder(connection);order.verify(connection).rollback();order.verify(connection).setAutoCommit(true);}
            verify(provider).releaseConnection(grant.companyId().toString(),connection);
        }
    }
}
