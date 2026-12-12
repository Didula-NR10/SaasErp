package com.saaserp.erp.platform.tenancy.infrastructure;

import java.sql.*;
import java.util.Properties;
import java.util.UUID;
import com.zaxxer.hikari.HikariDataSource;
import com.saaserp.erp.platform.tenancy.domain.TenantFoundationState;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

/** Unit policy tests only; real issuer/database authority is proved by Stage03TenantRegistryPostgresTest. */
class JdbcTenantInitializationRepositoryTest {
    final UUID event=UUID.randomUUID(),claim=UUID.randomUUID(),correlation=UUID.randomUUID();
    HikariDataSource pool(Properties properties,String url,Connection connection)throws Exception {
        var pool=mock(HikariDataSource.class);
        when(pool.getMaximumPoolSize()).thenReturn(2);when(pool.getMinimumIdle()).thenReturn(0);
        when(pool.getConnectionTimeout()).thenReturn(1000L);when(pool.getDataSourceProperties()).thenReturn(properties);
        when(pool.getJdbcUrl()).thenReturn(url);when(pool.getConnection()).thenReturn(connection);
        return pool;
    }
    Connection connection(boolean ssl,boolean autocommit)throws Exception {
        var c=mock(Connection.class);when(c.getAutoCommit()).thenReturn(autocommit);
        var q=mock(Statement.class);var tls=mock(ResultSet.class);when(c.createStatement()).thenReturn(q);
        when(q.executeQuery("SELECT ssl FROM pg_stat_ssl WHERE pid=pg_backend_pid()")).thenReturn(tls);
        when(tls.next()).thenReturn(true);when(tls.getBoolean(1)).thenReturn(ssl);
        var timeout=mock(PreparedStatement.class);when(c.prepareStatement("SELECT set_config('statement_timeout',?,false)")).thenReturn(timeout);
        var init=mock(PreparedStatement.class);var row=mock(ResultSet.class);
        when(c.prepareStatement("SELECT provisioning_security.initialize_tenant_foundation(?,?,?)")).thenReturn(init);
        when(init.executeQuery()).thenReturn(row);when(row.next()).thenReturn(true);when(row.getString(1)).thenReturn("BASE_READY");
        return c;
    }
    Properties verified(){var p=new Properties();p.setProperty("sslmode","verify-full");return p;}
    @Test void driverEffectiveUrlOverridesCannotDowngradeVerifiedProperties()throws Exception {
        for(String mode:new String[]{"require","prefer","disable"}) {
            var c=connection(true,true);var p=pool(verified(),"jdbc:postgresql://db.example.test/hich_erp?sslmode="+mode,c);
            var adapter=new JdbcTenantInitializationRepository(p);
            assertThrows(IllegalStateException.class,()->adapter.initialize(event,claim,correlation));
            verify(c,never()).prepareStatement(anyString());verify(c).close();
        }
    }
    @Test void customTlsFactoriesAndHostnameOverridesAreRejected()throws Exception {
        for(String option:new String[]{"sslfactory","sslhostnameverifier"})for(boolean inUrl:new boolean[]{false,true}) {
            var props=verified();String url="jdbc:postgresql://db.example.test/hich_erp";
            if(inUrl)url+="?"+option+"=UnapprovedOverride";else props.setProperty(option,"UnapprovedOverride");
            var c=connection(true,true);var adapter=new JdbcTenantInitializationRepository(pool(props,url,c));
            assertThrows(IllegalStateException.class,()->adapter.initialize(event,claim,correlation));
            verify(c,never()).prepareStatement(anyString());
        }
    }
    @Test void verifiedConfigurationAlsoRequiresActualServerSsl()throws Exception {
        for(Properties props:new Properties[]{new Properties(),verified()}) {
            var c=connection(false,true);var adapter=new JdbcTenantInitializationRepository(pool(props,null,c));
            assertThrows(IllegalStateException.class,()->adapter.initialize(event,claim,correlation));
            verify(c,never()).prepareStatement(anyString());
        }
    }
    @Test void verifiedFullPropertiesAndVerifiedFullUrlsPermitOnlyTheGuardedCapability()throws Exception {
        for(boolean inUrl:new boolean[]{true,false}) {
            var c=connection(true,true);var adapter=new JdbcTenantInitializationRepository(pool(inUrl?new Properties():verified(),inUrl?"jdbc:postgresql://db.example.test/hich_erp?sslmode=verify-full":null,c));
            assertEquals(TenantFoundationState.BASE_READY,adapter.initialize(event,claim,correlation));
            verify(c).setNetworkTimeout(any(),intThat(timeout->timeout>0&&timeout<=15000));
            verify(c).prepareStatement("SELECT set_config('statement_timeout',?,false)");
            verify(c).prepareStatement("SELECT provisioning_security.initialize_tenant_foundation(?,?,?)");
        }
    }
    @Test void invalidClaimsExistingTransactionsAndTransportFailuresFailClosedWithRedactedErrors()throws Exception {
        var c=connection(true,false);var p=pool(verified(),null,c);var adapter=new JdbcTenantInitializationRepository(p);
        assertThrows(IllegalArgumentException.class,()->adapter.reserve(null,claim,correlation));
        assertThrows(IllegalArgumentException.class,()->adapter.initialize(event,null,correlation));
        verify(p,never()).getConnection();
        assertThrows(IllegalStateException.class,()->adapter.initialize(event,claim,correlation));
        verify(c,never()).createStatement();
        var other=connection(true,true);var rejecting=new JdbcTenantInitializationRepository(pool(verified(),null,other),connection->{throw new SQLException("Sensitive diagnostic must not escape");});
        var denied=assertThrows(IllegalStateException.class,()->rejecting.initialize(event,claim,correlation));
        assertNull(denied.getCause());assertFalse(denied.getMessage().contains("Sensitive"));
        assertEquals("JdbcTenantInitializationRepository[REDACTED]",rejecting.toString());
    }
    @Test void unboundedIssuerPoolsCannotEnterThePrivilegedGraph()throws Exception {
        var p=pool(verified(),null,null);
        when(p.getMaximumPoolSize()).thenReturn(3);assertThrows(IllegalArgumentException.class,()->new JdbcTenantInitializationRepository(p));
        when(p.getMaximumPoolSize()).thenReturn(2);when(p.getMinimumIdle()).thenReturn(1);assertThrows(IllegalArgumentException.class,()->new JdbcTenantInitializationRepository(p));
        when(p.getMinimumIdle()).thenReturn(0);when(p.getConnectionTimeout()).thenReturn(2001L);assertThrows(IllegalArgumentException.class,()->new JdbcTenantInitializationRepository(p));
        when(p.getConnectionTimeout()).thenReturn(249L);assertThrows(IllegalArgumentException.class,()->new JdbcTenantInitializationRepository(p));
        when(p.getConnectionTimeout()).thenReturn(1000L);when(p.getMaximumPoolSize()).thenReturn(0);assertThrows(IllegalArgumentException.class,()->new JdbcTenantInitializationRepository(p));
        verify(p,never()).getConnection();
    }
}
