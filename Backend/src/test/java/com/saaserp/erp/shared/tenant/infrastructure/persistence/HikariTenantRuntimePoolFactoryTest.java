package com.saaserp.erp.shared.tenant.infrastructure.persistence;

import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import com.zaxxer.hikari.*;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.domain.TenantId;
import com.saaserp.erp.shared.tenant.infrastructure.credential.TenantCredentialCipher;
import com.saaserp.erp.shared.tenant.infrastructure.pool.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class HikariTenantRuntimePoolFactoryTest {
    private static EncryptedCredential credential() {
        return new EncryptedCredential(new CredentialBinding(new TenantId(UUID.randomUUID()),"hich_erp_test",CredentialBinding.Purpose.RUNTIME,1,Instant.now().plusSeconds(60)),"unit",new byte[12],new byte[16]);
    }
    @Test void physicalCloseKeepsPrimaryFailureAndServerAcknowledgementFailureSanitized() throws Exception {
        var credential=credential();var cipher=mock(TenantCredentialCipher.class);when(cipher.purpose()).thenReturn(CredentialBinding.Purpose.RUNTIME);
        when(cipher.open(credential,credential.binding())).thenAnswer(call->new CredentialSecret(UUID.randomUUID().toString().toCharArray()));
        var raw=mock(org.postgresql.core.BaseConnection.class);when(raw.unwrap(org.postgresql.PGConnection.class)).thenReturn(raw);when(raw.getBackendPID()).thenReturn(44);
        var statement=mock(PreparedStatement.class);var row=mock(ResultSet.class);when(raw.prepareStatement(anyString())).thenReturn(statement);when(statement.executeQuery()).thenReturn(row);when(row.next()).thenReturn(true);when(row.getBoolean(1)).thenReturn(true);
        doThrow(new SQLException("private physical close canary")).when(raw).close();
        var permit=mock(TenantConnectionAdmission.Physical.class);doThrow(new SQLException("private reservation canary")).when(permit).releaseAfterClose();
        var generation=mock(TenantConnectionAdmission.Generation.class);when(generation.reservePhysical(any())).thenReturn(permit);
        var config=new AtomicReference<HikariConfig>();var password=new AtomicReference<char[]>();
        try(var construction=mockConstruction(HikariDataSource.class,(mock,context)->config.set((HikariConfig)context.arguments().getFirst()))) {
            var factory=new HikariTenantRuntimePoolFactory(cipher,(binding,copy)->{password.set(copy);return raw;},2);
            try(var pool=factory.create(credential,generation)) {
                var physical=config.get().getDataSource().getConnection();
                assertArrayEquals(new char[password.get().length],password.get());
                var failure=assertThrows(SQLException.class,physical::close);
                assertEquals("Tenant runtime connection rejected",failure.getMessage());assertNull(failure.getCause());
                assertEquals(1,failure.getSuppressed().length);assertEquals("Tenant runtime connection rejected",failure.getSuppressed()[0].getMessage());
                var order=inOrder(raw,permit);order.verify(raw).close();order.verify(permit).releaseAfterClose();
                physical.close();verify(raw,times(1)).close();verify(permit,times(1)).releaseAfterClose();
                assertEquals("TenantPhysicalConnection[REDACTED]",physical.toString());
            }
        }
    }
    @Test void failedIdentityCheckClosesPhysicalSessionBeforeReservationReleaseAndWipesPassword() throws Exception {
        var credential=credential();var cipher=mock(TenantCredentialCipher.class);when(cipher.purpose()).thenReturn(CredentialBinding.Purpose.RUNTIME);
        when(cipher.open(credential,credential.binding())).thenAnswer(call->new CredentialSecret(new char[]{'x'}));
        var raw=mock(Connection.class);var statement=mock(PreparedStatement.class);var row=mock(ResultSet.class);
        when(raw.prepareStatement(anyString())).thenReturn(statement);when(statement.executeQuery()).thenReturn(row);when(row.next()).thenReturn(true);
        var permit=mock(TenantConnectionAdmission.Physical.class);var generation=mock(TenantConnectionAdmission.Generation.class);when(generation.reservePhysical(any())).thenReturn(permit);
        var config=new AtomicReference<HikariConfig>();var password=new AtomicReference<char[]>();
        try(var construction=mockConstruction(HikariDataSource.class,(mock,context)->config.set((HikariConfig)context.arguments().getFirst()))) {
            try(var pool=new HikariTenantRuntimePoolFactory(cipher,(binding,copy)->{password.set(copy);return raw;},2).create(credential,generation)) {
                assertThrows(SQLException.class,()->config.get().getDataSource().getConnection());
                var order=inOrder(raw,permit);order.verify(raw).close();order.verify(permit).releaseAfterClose();verify(permit,never()).bind(any());
                assertArrayEquals(new char[1],password.get());
            }
        }
    }
    @Test void rejectsUnapprovedLimitsMigrationKeyAuthorityAndInvalidTlsEndpointsBeforeUse() {
        var cipher=mock(TenantCredentialCipher.class);when(cipher.purpose()).thenReturn(CredentialBinding.Purpose.RUNTIME);
        for(int limit:new int[]{0,1,3,9})assertThrows(IllegalArgumentException.class,()->new HikariTenantRuntimePoolFactory(cipher,(b,p)->null,limit));
        when(cipher.purpose()).thenReturn(CredentialBinding.Purpose.MIGRATION);
        assertThrows(IllegalArgumentException.class,()->new HikariTenantRuntimePoolFactory(cipher,(b,p)->null));
        for(String host:new String[]{"localhost;command","", "a".repeat(254)})assertThrows(IllegalArgumentException.class,()->HikariTenantRuntimePoolFactory.verifiedPostgres(host,5432,"/private/ca.crt"));
        for(int port:new int[]{0,65536})assertThrows(IllegalArgumentException.class,()->HikariTenantRuntimePoolFactory.verifiedPostgres("localhost",port,"/private/ca.crt"));
        assertThrows(IllegalArgumentException.class,()->HikariTenantRuntimePoolFactory.verifiedPostgres(null,5432,"/private/ca.crt"));
        assertThrows(IllegalArgumentException.class,()->HikariTenantRuntimePoolFactory.verifiedPostgres("localhost",5432,null));
        assertThrows(IllegalArgumentException.class,()->HikariTenantRuntimePoolFactory.verifiedPostgres("localhost",5432,"relative.crt"));
    }
    @Test void idleReclaimRequiresLocalOwnershipAndPositiveClaimBeforePhysicalEviction() throws Exception {
        var credential=credential();var cipher=mock(TenantCredentialCipher.class);when(cipher.purpose()).thenReturn(CredentialBinding.Purpose.RUNTIME);
        when(cipher.open(credential,credential.binding())).thenAnswer(call->new CredentialSecret(new char[]{'x'}));
        var raw=mock(org.postgresql.core.BaseConnection.class);when(raw.unwrap(org.postgresql.PGConnection.class)).thenReturn(raw);when(raw.getBackendPID()).thenReturn(44);
        var statement=mock(PreparedStatement.class);var row=mock(ResultSet.class);when(raw.prepareStatement(anyString())).thenReturn(statement);when(statement.executeQuery()).thenReturn(row);when(row.next()).thenReturn(true);when(row.getBoolean(1)).thenReturn(true);
        var permit=mock(TenantConnectionAdmission.Physical.class);var generation=mock(TenantConnectionAdmission.Generation.class);when(generation.reservePhysical(any())).thenReturn(permit);
        var config=new AtomicReference<HikariConfig>();var state=mock(HikariPoolMXBean.class);when(state.getIdleConnections()).thenReturn(1);
        var idle=mock(Connection.class);when(idle.unwrap(org.postgresql.PGConnection.class)).thenReturn(raw);
        try(var construction=mockConstruction(HikariDataSource.class,(source,context)->{config.set((HikariConfig)context.arguments().getFirst());when(source.getHikariPoolMXBean()).thenReturn(state);when(source.getConnection()).thenReturn(idle);})) {
            try(var pool=new HikariTenantRuntimePoolFactory(cipher,(b,p)->raw,2).create(credential,generation)) {
                var physical=config.get().getDataSource().getConnection();var source=construction.constructed().getFirst();assertFalse(pool.quiescent());
                assertEquals(0,pool.reclaimIdle(0));assertEquals(0,pool.reclaimIdle(9));
                when(state.getThreadsAwaitingConnection()).thenReturn(1);assertEquals(0,pool.reclaimIdle(1));when(state.getThreadsAwaitingConnection()).thenReturn(0);
                when(state.getIdleConnections()).thenReturn(0);assertEquals(0,pool.reclaimIdle(1));when(state.getIdleConnections()).thenReturn(1);
                when(raw.getBackendPID()).thenReturn(45);assertEquals(0,pool.reclaimIdle(1));when(raw.getBackendPID()).thenReturn(44);
                assertEquals(0,pool.reclaimIdle(1));verify(source,never()).evictConnection(any());
                when(permit.claimIdle()).thenReturn(true);doAnswer(call->{physical.close();return null;}).when(source).evictConnection(idle);
                assertEquals(1,pool.reclaimIdle(1));verify(permit).releaseAfterClose();assertTrue(pool.quiescent());
                when(state.getActiveConnections()).thenReturn(1);assertFalse(pool.quiescent());when(state.getActiveConnections()).thenReturn(0);when(state.getThreadsAwaitingConnection()).thenReturn(1);assertFalse(pool.quiescent());when(state.getThreadsAwaitingConnection()).thenReturn(0);
                when(source.getConnection()).thenThrow(new SQLException("private checkout canary"));assertEquals(0,pool.reclaimIdle(1));
                pool.retire();pool.retire();assertEquals(0,pool.reclaimIdle(1));assertThrows(SQLException.class,pool::acquire);assertThrows(SQLException.class,()->config.get().getDataSource().getConnection());verify(state,times(1)).softEvictConnections();
            }
        }
    }
    @Test void invalidTransactionAndFailedEvictionCloseThePoolWithoutReturningAConnection() throws Exception {
        var cipher=mock(TenantCredentialCipher.class);when(cipher.purpose()).thenReturn(CredentialBinding.Purpose.RUNTIME);var credential=credential();
        var connection=mock(Connection.class);var state=mock(HikariPoolMXBean.class);
        try(var construction=mockConstruction(HikariDataSource.class,(source,context)->{when(source.getHikariPoolMXBean()).thenReturn(state);when(source.getConnection()).thenReturn(connection);})) {
            try(var pool=new HikariTenantRuntimePoolFactory(cipher,(b,p)->null,2).create(credential,mock(TenantConnectionAdmission.Generation.class))){
                when(connection.isClosed()).thenReturn(true);assertThrows(SQLException.class,()->pool.release(connection));pool.invalidate(connection);
                when(connection.isClosed()).thenReturn(false);assertThrows(SQLException.class,()->pool.release(connection));
                doThrow(new SQLException("private close canary")).when(connection).close();pool.invalidate(connection);verify(construction.constructed().getFirst(),atLeastOnce()).close();
            }
        }
    }

}
