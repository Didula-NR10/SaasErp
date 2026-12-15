package com.saaserp.erp.platform.tenancy.infrastructure;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import com.zaxxer.hikari.HikariDataSource;
import com.saaserp.erp.platform.identity.application.IdentityRepository;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.shared.tenant.application.TenantContext;
import com.saaserp.erp.shared.tenant.domain.TenantId;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JdbcTenantOperationFenceTest {
 static final class Fixture {
  final HikariDataSource source=mock(HikariDataSource.class);
  final IdentityRepository identities=mock(IdentityRepository.class);
  final Connection connection=mock(Connection.class);
  final PreparedStatement query=mock(PreparedStatement.class);
  final ResultSet rows=mock(ResultSet.class);
  final SessionGrant grant=new SessionGrant(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"fixture.example.test",1,1,1,Instant.now(),false,"PASSWORD");
  final UUID token=UUID.randomUUID();
  final JdbcTenantOperationFence fence;
  Fixture()throws Exception {
   when(source.getMaximumPoolSize()).thenReturn(1);when(source.getMinimumIdle()).thenReturn(0);when(source.getConnectionTimeout()).thenReturn(1000L);
   when(source.getConnection()).thenReturn(connection);when(connection.getAutoCommit()).thenReturn(true);when(connection.prepareStatement(anyString())).thenReturn(query);when(query.executeQuery()).thenReturn(rows);when(rows.next()).thenReturn(true);when(rows.getObject(1,UUID.class)).thenReturn(token);when(rows.getBoolean(1)).thenReturn(true);when(identities.isCurrent(grant)).thenReturn(true);
   fence=new JdbcTenantOperationFence(source,identities);
  }
  TenantContext context(){return new TenantContext(new TenantId(grant.companyId()));}
 }
 @Test void principalAndScopeChecksRejectBeforeCheckingOutAnyControlConnection()throws Exception {
  var f=new Fixture();
  assertThrows(AccessDeniedException.class,()->f.fence.prepare(f.context()));
  for(String product:new String[]{null,"unapproved"})assertThrows(AccessDeniedException.class,()->f.fence.begin(f.grant,product,"erp.orders.read"));
  for(String permission:new String[]{null,"platform.admin","erp.orders.read;SELECT"})assertThrows(AccessDeniedException.class,()->f.fence.begin(f.grant,"salon",permission));
  assertThrows(AccessDeniedException.class,()->f.fence.begin(null,"salon","erp.orders.read"));
  try(var scope=f.fence.begin(f.grant,"salon","erp.orders.read")){
   assertThrows(AccessDeniedException.class,scope::token);
   assertThrows(AccessDeniedException.class,()->f.fence.begin(f.grant,"salon","erp.orders.read"));
   assertThrows(AccessDeniedException.class,()->f.fence.prepare(new TenantContext(new TenantId(UUID.randomUUID()))));
  }
  verify(f.source,never()).getConnection();
 }
 @Test void issuedTokenCannotBeReissuedAndClosedScopeAndLeaseRejectReuse()throws Exception {
  var f=new Fixture();var scope=f.fence.begin(f.grant,"mobile_shop","erp.orders.read");var prepared=f.fence.prepare(f.context());
  var lease=prepared.acquire(Duration.ofSeconds(1));assertEquals(f.token,scope.token());assertTrue(lease.current());
  assertThrows(AccessDeniedException.class,()->prepared.acquire(Duration.ofSeconds(1)));
  lease.close();assertFalse(lease.current());scope.close();scope.close();
  assertThrows(AccessDeniedException.class,scope::token);assertThrows(AccessDeniedException.class,()->prepared.acquire(Duration.ofSeconds(1)));
  assertEquals("TenantOperationScope[REDACTED]",scope.toString());
 }
 @Test void revocationMissingTokensMissingRowsAndTransactionalControlsFailClosed()throws Exception {
  for(String mode:new String[]{"revoked","null-token","no-row","transaction","timeout"}){
   var f=new Fixture();
   if(mode.equals("revoked"))when(f.identities.isCurrent(f.grant)).thenReturn(false);
   if(mode.equals("null-token"))when(f.rows.getObject(1,UUID.class)).thenReturn(null);
   if(mode.equals("no-row"))when(f.rows.next()).thenReturn(false);
   if(mode.equals("transaction"))when(f.connection.getAutoCommit()).thenReturn(false);
   try(var scope=f.fence.begin(f.grant,"salon","erp.orders.read")){
    var prepared=f.fence.prepare(f.context());
    assertThrows(AccessDeniedException.class,()->prepared.acquire(mode.equals("timeout")?Duration.ZERO:Duration.ofSeconds(1)));
   }
   if(mode.equals("revoked"))verify(f.source,never()).getConnection();else verify(f.connection).close();
  }
 }
 @Test void failedReleaseDoesNotPermitStaleLeaseOrScopeReuse()throws Exception {
  var f=new Fixture();var scope=f.fence.begin(f.grant,"salon","erp.orders.read");var lease=f.fence.prepare(f.context()).acquire(Duration.ofSeconds(1));
  when(f.source.getConnection()).thenThrow(new SQLException("private diagnostic canary"));
  assertDoesNotThrow(scope::close);assertFalse(lease.current());assertThrows(AccessDeniedException.class,scope::token);
  try(var next=f.fence.begin(f.grant,"salon","erp.orders.read")){assertThrows(AccessDeniedException.class,()->f.fence.prepare(f.context()).acquire(Duration.ofSeconds(1)));}
 }
 @Test void constructorRejectsUnboundedOrIdleControlPools()throws Exception {
  assertThrows(IllegalArgumentException.class,()->new JdbcTenantOperationFence(null,mock(IdentityRepository.class)));
  for(int maximum:new int[]{0,3}){var f=new Fixture();when(f.source.getMaximumPoolSize()).thenReturn(maximum);assertThrows(IllegalArgumentException.class,()->new JdbcTenantOperationFence(f.source,f.identities));}
  var f=new Fixture();when(f.source.getMinimumIdle()).thenReturn(1);assertThrows(IllegalArgumentException.class,()->new JdbcTenantOperationFence(f.source,f.identities));when(f.source.getMinimumIdle()).thenReturn(0);when(f.source.getConnectionTimeout()).thenReturn(2001L);assertThrows(IllegalArgumentException.class,()->new JdbcTenantOperationFence(f.source,f.identities));
 }
}
