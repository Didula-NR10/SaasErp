package com.saaserp.erp.platform.tenancy.infrastructure;

import java.sql.*;
import java.util.UUID;
import java.time.Instant;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.shared.tenant.application.TenantUnitOfWork;
import com.saaserp.erp.shared.tenant.infrastructure.persistence.JdbcTenantTransaction;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class JdbcTenantUnitOfWorkTest {
    private static final TenantUnitOfWork.Operation OP=new TenantUnitOfWork.Operation("mobile_shop","erp.inventory.read","erp.inventory");
    private final JdbcTenantTransaction transactions=new JdbcTenantTransaction();
    private final JdbcTenantResourceQueries queries=mock(JdbcTenantResourceQueries.class);
    private final Connection connection=mock(Connection.class);
    private final PreparedStatement query=mock(PreparedStatement.class);
    private final ResultSet rows=mock(ResultSet.class);
    private final SessionGrant grant=new SessionGrant(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"tenant.example.test",1,1,1,Instant.now(),false);

    private JdbcTenantUnitOfWork ready()throws Exception {
        when(connection.prepareStatement(anyString())).thenReturn(query);
        when(query.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true,true,false);
        when(rows.getBoolean(anyInt())).thenReturn(true);
        doAnswer(call->((JdbcTenantResourceQueries.SqlWork<?>)call.getArgument(3)).execute(connection,"tenant_"+grant.companyId().toString().replace("-","")))
                .when(queries).execute(eq(grant),eq(OP.product()),eq(OP.permission()),any());
        return new JdbcTenantUnitOfWork(queries,transactions,()->grant);
    }

    @Test void repositoriesJoinOneConnectionAndScopeIsRemovedBeforeReturning()throws Exception {
        var unit=ready();assertEquals("done",unit.execute(OP,()->{assertSame(connection,transactions.connection());return "done";}));
        assertThrows(IllegalStateException.class,transactions::connection);
        verify(query,times(2)).setString(2,"03706ada347476bcbc1f576454af304dae73c5179f25534396c3d6d9d71cf326");
        verify(connection,never()).commit(); // The owning resource executor, not repository scope, commits.
    }
    @Test void missingActorCannotReachAdmission() {
        var unit=new JdbcTenantUnitOfWork(queries,transactions,()->null);
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->unit.execute(OP,()->null));
        verifyNoInteractions(queries);
    }
    @Test void falseFeatureNeverExecutesApplicationWork()throws Exception {
        var unit=ready();when(rows.getBoolean(1)).thenReturn(false);
        var work=mock(TenantUnitOfWork.Work.class);
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->unit.execute(OP,work));
        verifyNoInteractions(work);assertThrows(IllegalStateException.class,transactions::connection);
    }
    @Test void staleOrForeignCoreMarkerNeverExecutesWork()throws Exception {
        var unit=ready();when(rows.getBoolean(2)).thenReturn(false);
        var work=mock(TenantUnitOfWork.Work.class);
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->unit.execute(OP,work));
        verifyNoInteractions(work);
    }
    @Test void applicationErrorClearsTheInfrastructureScope()throws Exception {
        var unit=ready();assertThrows(AssertionError.class,()->unit.execute(OP,()->{throw new AssertionError("failure");}));
        assertThrows(IllegalStateException.class,transactions::connection);
    }
    @Test void nestedWorkCannotObtainAnotherTransaction()throws Exception {
        var unit=ready();unit.execute(OP,()->{assertThrows(IllegalStateException.class,()->unit.execute(OP,()->null));return null;});
        verify(queries,times(1)).execute(any(),anyString(),anyString(),any());
    }
    @Test void transactionScopeIsNotInheritedAndCannotBeClosedByAnotherThread()throws Exception {
        try(var scope=transactions.bind(connection)) {
            try(var executor=java.util.concurrent.Executors.newSingleThreadExecutor()) {
                executor.submit(()->{assertThrows(IllegalStateException.class,transactions::connection);assertThrows(IllegalStateException.class,scope::close);}).get();
            }
            assertSame(connection,transactions.connection());
        }
        assertThrows(IllegalStateException.class,transactions::connection);
    }
    @Test void invalidProductPermissionAndFeatureAreRejectedBeforeWork() {
        assertThrows(IllegalArgumentException.class,()->new TenantUnitOfWork.Operation("../core","erp.inventory.read","erp.inventory"));
        assertThrows(IllegalArgumentException.class,()->new TenantUnitOfWork.Operation("salon","company.billing.read","erp.inventory"));
        assertThrows(IllegalArgumentException.class,()->new TenantUnitOfWork.Operation("salon","erp.inventory.read","../feature"));
    }
}
