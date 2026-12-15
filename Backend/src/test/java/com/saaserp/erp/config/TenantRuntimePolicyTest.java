package com.saaserp.erp.config;

import java.sql.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TenantRuntimePolicyTest {
    @ParameterizedTest
    @CsvSource({"false,false", "true,true", "false,true", "true,false"})
    void configuredPolicyMustMatchInstalledMigration(boolean expanded,boolean installed)throws Exception {
        var source=mock(DataSource.class);var connection=mock(Connection.class);
        var statement=mock(Statement.class);var rows=mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection);when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(rows);when(rows.next()).thenReturn(true);
        when(rows.getBoolean(1)).thenReturn(installed);
        if(expanded==installed)assertDoesNotThrow(()->TenantRuntimeConfig.verifyInstalledPolicy(source,expanded));
        else assertThrows(IllegalStateException.class,()->TenantRuntimeConfig.verifyInstalledPolicy(source,expanded));
        verify(rows).close();verify(statement).close();verify(connection).close();
    }
    @Test void unavailablePolicyEvidenceCannotEnableRuntime()throws Exception {
        var source=mock(DataSource.class);when(source.getConnection()).thenThrow(new SQLException("Unavailable"));
        assertThrows(SQLException.class,()->TenantRuntimeConfig.verifyInstalledPolicy(source,false));
        assertThrows(SQLException.class,()->TenantRuntimeConfig.verifyInstalledPolicy(source,true));
    }
    @Test void emptyPolicyEvidenceIsRejectedAndConnectionIsReturned()throws Exception {
        var source=mock(DataSource.class);var connection=mock(Connection.class);
        var statement=mock(Statement.class);var rows=mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection);when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(rows);when(rows.next()).thenReturn(false);
        assertThrows(IllegalStateException.class,()->TenantRuntimeConfig.verifyInstalledPolicy(source,false));
        verify(connection).close();
    }
    @Test void runtimeRejectsUnverifiedConflictingOrPrivilegedEndpointsBeforePoolConstruction()throws Exception {
        var config=new TenantRuntimeConfig();var identities=mock(com.saaserp.erp.platform.identity.application.IdentityRepository.class);
        String base="jdbc:postgresql://localhost:5432/hich_erp_test";
        try(var construction=mockConstruction(com.zaxxer.hikari.HikariDataSource.class)){
            for(String url:new String[]{"not-jdbc",base,base+"?sslmode=disable",base+"?sslmode=verify-full&sslfactory=untrusted",base+"?sslmode=verify-full&sslhostnameverifier=untrusted",base+"?sslmode=verify-full&user=other",base+"?sslmode=verify-full&password=untrusted","jdbc:postgresql://elsewhere:5432/hich_erp_test?sslmode=verify-full","jdbc:postgresql://localhost:5433/hich_erp_test?sslmode=verify-full","jdbc:postgresql://localhost:5432/unapproved?sslmode=verify-full"})
                assertThrows(IllegalStateException.class,()->config.tenantResourceQueries(identities,url,"hich_runtime_test","fixture","/private/runtime.properties","localhost",5432,"/private/ca.crt",java.util.UUID.randomUUID(),false));
            assertThrows(IllegalStateException.class,()->config.tenantResourceQueries(identities,base+"?sslmode=verify-full","hich_issuer_test","fixture","/private/runtime.properties","localhost",5432,"/private/ca.crt",java.util.UUID.randomUUID(),false));
            assertTrue(construction.constructed().isEmpty());
        }
    }
    @Test void authorizedRuntimeGraphUsesMatchingInstalledPolicyAndOnlyBoundedPurposeSeparatedPools()throws Exception {
        for(boolean expanded:new boolean[]{false,true}){
            var connection=mock(Connection.class);var query=mock(Statement.class);var row=mock(ResultSet.class);
            when(connection.createStatement()).thenReturn(query);when(query.executeQuery(anyString())).thenReturn(row);when(row.next()).thenReturn(true);when(row.getBoolean(1)).thenReturn(expanded);
            var register=mock(PreparedStatement.class);var registered=mock(ResultSet.class);when(connection.prepareStatement(anyString())).thenReturn(register);when(register.executeQuery()).thenReturn(registered);when(registered.next()).thenReturn(true);when(registered.getObject(1)).thenReturn(expanded);
            var configs=new java.util.ArrayList<com.zaxxer.hikari.HikariConfig>();
            try(var materials=mockConstruction(com.saaserp.erp.shared.tenant.infrastructure.credential.FileCredentialMaterial.class);
                var sources=mockConstruction(com.zaxxer.hikari.HikariDataSource.class,(source,context)->{
                    var config=(com.zaxxer.hikari.HikariConfig)context.arguments().getFirst();configs.add(config);
                    when(source.getConnection()).thenReturn(connection);when(source.getMaximumPoolSize()).thenReturn(config.getMaximumPoolSize());when(source.getMinimumIdle()).thenReturn(0);when(source.getConnectionTimeout()).thenReturn(1000L);
                })){
                var service=new TenantRuntimeConfig().tenantResourceQueries(mock(com.saaserp.erp.platform.identity.application.IdentityRepository.class),"jdbc:postgresql://localhost:5432/hich_erp_test?sslmode=verify-full","hich_runtime_test",java.util.UUID.randomUUID().toString(),"/private/runtime.properties","localhost",5432,"/private/ca.crt",java.util.UUID.randomUUID(),expanded);
                assertEquals(1,configs.size());assertEquals(expanded?2:1,configs.getFirst().getMaximumPoolSize());assertEquals(0,configs.getFirst().getMinimumIdle());
                assertEquals(1,materials.constructed().size());
                ((AutoCloseable)service).close();verify(sources.constructed().getFirst()).close();
            }
        }
    }
    @Test void startupPolicyMismatchClosesControlPoolAndSuppressesPrivilegedDiagnostics()throws Exception {
        var connection=mock(Connection.class);var query=mock(Statement.class);var row=mock(ResultSet.class);
        when(connection.createStatement()).thenReturn(query);when(query.executeQuery(anyString())).thenReturn(row);when(row.next()).thenReturn(true);when(row.getBoolean(1)).thenReturn(false);
        try(var materials=mockConstruction(com.saaserp.erp.shared.tenant.infrastructure.credential.FileCredentialMaterial.class);
            var sources=mockConstruction(com.zaxxer.hikari.HikariDataSource.class,(source,context)->when(source.getConnection()).thenReturn(connection))){
            var failure=assertThrows(IllegalStateException.class,()->new TenantRuntimeConfig().tenantResourceQueries(mock(com.saaserp.erp.platform.identity.application.IdentityRepository.class),"jdbc:postgresql://localhost:5432/hich_erp_test?sslmode=verify-full","hich_runtime_test",java.util.UUID.randomUUID().toString(),"/private/runtime.properties","localhost",5432,"/private/ca.crt",java.util.UUID.randomUUID(),true));
            assertEquals("Tenant runtime authority unavailable",failure.getMessage());assertNull(failure.getCause());verify(sources.constructed().getFirst()).close();
        }
    }

}
