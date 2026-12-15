package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.sql.*;
import java.util.*;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JdbcTenantCredentialControlTest {
    private static HikariDataSource source(String url,Properties properties) throws Exception {
        var source=mock(HikariDataSource.class);
        when(source.getMaximumPoolSize()).thenReturn(1);when(source.getMinimumIdle()).thenReturn(0);
        when(source.getConnectionTimeout()).thenReturn(1000L);when(source.getJdbcUrl()).thenReturn(url);when(source.getDataSourceProperties()).thenReturn(properties);
        return source;
    }
    @Test void verifiedUrlAndPropertiesRequireAnActuallyEncryptedBackend() throws Exception {
        for(boolean urlMode:new boolean[]{false,true}) {
            var properties=new Properties();if(!urlMode)properties.setProperty("sslmode","verify-full");
            var source=source("jdbc:postgresql://localhost/hich_erp_test"+(urlMode?"?sslmode=verify-full":""),properties);
            var connection=mock(Connection.class);when(source.getConnection()).thenReturn(connection);when(connection.getAutoCommit()).thenReturn(true);
            var tls=mock(Statement.class);var encrypted=mock(ResultSet.class);when(connection.createStatement()).thenReturn(tls);when(tls.executeQuery(anyString())).thenReturn(encrypted);when(encrypted.next()).thenReturn(true);when(encrypted.getBoolean(1)).thenReturn(true);
            var query=mock(PreparedStatement.class);var state=mock(ResultSet.class);when(connection.prepareStatement(anyString())).thenReturn(query);when(query.executeQuery()).thenReturn(state);when(state.next()).thenReturn(true);when(state.getString(1)).thenReturn("ACTIVE");
            assertEquals(JdbcTenantCredentialControl.State.ACTIVE,new JdbcTenantCredentialControl(source).state(UUID.randomUUID()));
            verify(connection).close();verify(tls).close();verify(encrypted).close();verify(query).close();verify(state).close();
        }
    }
    @Test void urlOverridesAndAlternateTrustProvidersAreRejectedBeforeStateAccess() throws Exception {
        for(String suffix:new String[]{"?sslmode=disable","?sslmode=verify-full&sslfactory=untrusted","?sslmode=verify-full&sslhostnameverifier=untrusted","?sslmode=verify-full&sslmode=disable"}) {
            var properties=new Properties();properties.setProperty("sslmode","verify-full");
            var source=source("jdbc:postgresql://localhost/hich_erp_test"+suffix,properties);
            var connection=mock(Connection.class);when(source.getConnection()).thenReturn(connection);when(connection.getAutoCommit()).thenReturn(true);
            var failure=assertThrows(IllegalStateException.class,()->new JdbcTenantCredentialControl(source).state(UUID.randomUUID()));
            assertNull(failure.getCause());verify(connection).close();verify(connection,never()).prepareStatement(anyString());
        }
    }
    @Test void missingTlsUnencryptedSessionAndUnsafeDatasourcePropertiesAreRejected() throws Exception {
        for(String scenario:new String[]{"missing-mode","sslfactory","sslhostnameverifier","no-row","plaintext"}) {
            var properties=new Properties();if(!scenario.equals("missing-mode"))properties.setProperty("sslmode","verify-full");
            if(scenario.equals("sslfactory")||scenario.equals("sslhostnameverifier"))properties.setProperty(scenario,"untrusted");
            var source=source(null,properties);var connection=mock(Connection.class);when(source.getConnection()).thenReturn(connection);when(connection.getAutoCommit()).thenReturn(true);
            var query=mock(Statement.class);var row=mock(ResultSet.class);when(connection.createStatement()).thenReturn(query);when(query.executeQuery(anyString())).thenReturn(row);when(row.next()).thenReturn(!scenario.equals("no-row"));
            assertThrows(IllegalStateException.class,()->new JdbcTenantCredentialControl(source).state(UUID.randomUUID()));
            verify(connection).close();verify(connection,never()).prepareStatement(anyString());
        }
    }
    @Test void expiredDeadlineAndOpenTransactionCloseControlConnectionWithoutCheckingAuthority() throws Exception {
        for(boolean expired:new boolean[]{true,false}) {
            var source=source(null,new Properties());var connection=mock(Connection.class);when(source.getConnection()).thenReturn(connection);when(connection.getAutoCommit()).thenReturn(expired);
            var transport=mock(JdbcTenantCredentialControl.AuthenticatedTransport.class);
            var control=new JdbcTenantCredentialControl(source,transport);if(expired)control=control.boundedUntil(System.nanoTime()-1);
            var bounded=control;
            assertThrows(IllegalStateException.class,()->bounded.state(UUID.randomUUID()));
            verifyNoInteractions(transport);verify(connection).close();verify(connection,never()).prepareStatement(anyString());
        }
    }
    @Test void uncertainStateAndDatabaseErrorsRemainSanitizedAndCloseResources() throws Exception {
        for(String value:new String[]{"missing","unknown","sql-error"}) {
            var source=source(null,new Properties());var connection=mock(Connection.class);when(source.getConnection()).thenReturn(connection);when(connection.getAutoCommit()).thenReturn(true);
            var query=mock(PreparedStatement.class);var row=mock(ResultSet.class);when(connection.prepareStatement(anyString())).thenReturn(query);when(query.executeQuery()).thenReturn(row);when(row.next()).thenReturn(!value.equals("missing"));when(row.getString(1)).thenReturn("UNKNOWN");
            if(value.equals("sql-error"))when(query.executeQuery()).thenThrow(new SQLException("private diagnostic canary"));
            var failure=assertThrows(IllegalStateException.class,()->new JdbcTenantCredentialControl(source,c->{}).state(UUID.randomUUID()));
            assertEquals("Credential control rejected; reconcile authoritative state before retry",failure.getMessage());assertNull(failure.getCause());verify(connection).close();verify(query).close();
        }
    }
    @Test void constructorRejectsEveryUnboundedPoolShapeAndMissingTransport() throws Exception {
        assertThrows(IllegalArgumentException.class,()->new JdbcTenantCredentialControl(mock(javax.sql.DataSource.class)));
        for(String shape:new String[]{"zero","large","idle","short","long"}) {
            var source=source(null,new Properties());
            if(shape.equals("zero"))when(source.getMaximumPoolSize()).thenReturn(0);if(shape.equals("large"))when(source.getMaximumPoolSize()).thenReturn(3);if(shape.equals("idle"))when(source.getMinimumIdle()).thenReturn(1);if(shape.equals("short"))when(source.getConnectionTimeout()).thenReturn(249L);if(shape.equals("long"))when(source.getConnectionTimeout()).thenReturn(2001L);
            assertThrows(IllegalArgumentException.class,()->new JdbcTenantCredentialControl(source));
        }
        assertThrows(NullPointerException.class,()->new JdbcTenantCredentialControl(source(null,new Properties()),null));
    }
    @Test void forgedIssuedBindingIsRejectedBeforeAnyCredentialMutation() throws Exception {
        var source=source(null,new Properties());var connection=mock(Connection.class);var query=mock(PreparedStatement.class);var row=mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection);when(connection.getAutoCommit()).thenReturn(true);when(connection.getCatalog()).thenReturn("hich_erp_test");when(connection.prepareStatement(anyString())).thenReturn(query);when(query.executeQuery()).thenReturn(row);when(row.next()).thenReturn(true);
        when(row.getObject("company_id",UUID.class)).thenReturn(UUID.randomUUID());when(row.getString("purpose")).thenReturn("RUNTIME");when(row.getLong("generation")).thenReturn(1L);when(row.getTimestamp("expires_at")).thenReturn(Timestamp.from(java.time.Instant.now().plusSeconds(60)));
        var control=new JdbcTenantCredentialControl(source,c->{});assertThrows(IllegalStateException.class,()->control.stage(UUID.randomUUID(),null));
        var binding=new com.saaserp.erp.shared.tenant.application.credential.CredentialBinding(new com.saaserp.erp.shared.tenant.domain.TenantId(UUID.randomUUID()),"hich_erp_test",com.saaserp.erp.shared.tenant.application.credential.CredentialBinding.Purpose.RUNTIME,1,java.time.Instant.now().plusSeconds(60));
        var issued=mock(TenantCredentialIssuer.Issued.class);when(issued.envelope()).thenReturn(new com.saaserp.erp.shared.tenant.application.credential.EncryptedCredential(binding,"unit",new byte[12],new byte[16]));
        assertThrows(IllegalStateException.class,()->control.stage(UUID.randomUUID(),issued));
        verify(connection,times(1)).prepareStatement("SELECT * FROM provisioning_security.credential_job_binding(?)");verify(connection).close();
    }
    @Test void alreadyRevokedJobDoesNotRepeatQuiescenceAndMissingStateCannotSucceed() throws Exception {
        var source=source(null,new Properties());var connection=mock(Connection.class);var query=mock(PreparedStatement.class);var settings=mock(Statement.class);var row=mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection);when(connection.getAutoCommit()).thenReturn(true);when(connection.createStatement()).thenReturn(settings);when(connection.prepareStatement(anyString())).thenReturn(query);when(query.executeQuery()).thenReturn(row);when(row.next()).thenReturn(true);when(row.getString(1)).thenReturn("REVOKED");
        var control=new JdbcTenantCredentialControl(source,c->{});assertEquals(JdbcTenantCredentialControl.State.REVOKED,control.revoke(UUID.randomUUID()));verify(query,times(1)).executeQuery();
        when(row.next()).thenReturn(false);assertThrows(IllegalStateException.class,()->control.activate(UUID.randomUUID()));
    }

}
