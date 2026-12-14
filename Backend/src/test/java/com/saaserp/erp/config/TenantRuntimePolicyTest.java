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
}
