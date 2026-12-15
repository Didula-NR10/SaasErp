package com.saaserp.erp.shared.tenant.infrastructure.pool;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import com.zaxxer.hikari.HikariDataSource;
import com.saaserp.erp.shared.tenant.application.credential.CredentialBinding;
import com.saaserp.erp.shared.tenant.domain.TenantId;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JdbcTenantConnectionAdmissionTest {
 static final class Fixture {
  final HikariDataSource source=mock(HikariDataSource.class);final Connection connection=mock(Connection.class);
  final UUID instance=UUID.randomUUID(),generation=UUID.randomUUID(),physical=UUID.randomUUID(),queue=UUID.randomUUID();
  final Map<String,Object> replies=new HashMap<>();final Map<String,AtomicInteger> calls=new HashMap<>();
  java.util.function.BiFunction<String,Integer,Object> override;
  Fixture(boolean expanded)throws Exception {
   when(source.getMaximumPoolSize()).thenReturn(1);when(source.getMinimumIdle()).thenReturn(0);when(source.getConnectionTimeout()).thenReturn(1000L);when(source.getConnection()).thenReturn(connection);
   replies.put("register_tenant_budget",true);replies.put("to_regprocedure",expanded);replies.put("next_tenant_idle_reclaim",generation);replies.put("enter_tenant_pool_queue",queue);replies.put("reserve_tenant_pool",generation);replies.put("reserve_tenant_physical",physical);replies.put("try_reserve_tenant_physical",physical);replies.put("claim_tenant_idle_physical",true);replies.put("release_tenant_physical",true);replies.put("release_tenant_pool",true);
   when(connection.prepareStatement(anyString())).thenAnswer(invocation->{
    String sql=invocation.getArgument(0);String name=sql.substring(sql.indexOf('.')+1,sql.indexOf('('));
    var query=mock(PreparedStatement.class);var rows=mock(ResultSet.class);when(query.executeQuery()).thenReturn(rows);when(rows.next()).thenReturn(true);
    when(rows.getObject(1)).thenAnswer(call->{int count=calls.computeIfAbsent(name,k->new AtomicInteger()).incrementAndGet();return override==null?replies.get(name):override.apply(name,count);});return query;
   });
  }
  JdbcTenantConnectionAdmission admission()throws Exception{return new JdbcTenantConnectionAdmission(source,instance,8,0,1);}
  CredentialBinding binding(){return new CredentialBinding(new TenantId(UUID.randomUUID()),"hich_erp_test",CredentialBinding.Purpose.RUNTIME,1,Instant.now().plusSeconds(60));}
 }
 @Test void baselineNeverOffersIdleReclaimAndRejectsMigrationGenerationsAndExpiredAcquisition()throws Exception {
  var f=new Fixture(false);var admission=f.admission();assertFalse(admission.supportsIdleReclamation());assertTrue(admission.nextIdleReclaim().isEmpty());
  var binding=f.binding();assertThrows(SQLException.class,()->admission.reserveGeneration(new CredentialBinding(binding.tenant(),binding.database(),CredentialBinding.Purpose.MIGRATION,1,binding.expiresAt()),Duration.ofSeconds(1)));
  try(var queue=admission.enterQueue(Duration.ofSeconds(1))){assertNotNull(queue);}
  var generation=admission.reserveGeneration(binding,Duration.ofSeconds(1));assertThrows(SQLException.class,()->generation.reservePhysical(Duration.ZERO));
  var physical=generation.reservePhysical(Duration.ofSeconds(1));assertFalse(physical.claimIdle());assertEquals("TenantPhysicalAdmission[REDACTED]",physical.toString());assertEquals("TenantGenerationAdmission[REDACTED]",generation.toString());
  physical.releaseAfterClose();assertTrue(generation.releaseIfQuiescent());
 }
 @Test void fairReclaimRequiresOwnedGenerationAndCapacityWaitsForPositiveServerAcknowledgement()throws Exception {
  var f=new Fixture(true);var admission=f.admission();assertTrue(admission.supportsIdleReclamation());assertTrue(admission.nextIdleReclaim().isEmpty());
  var binding=f.binding();var generation=admission.reserveGeneration(binding,Duration.ofSeconds(1));assertEquals(binding,admission.nextIdleReclaim().orElseThrow().binding());
  f.override=(name,count)->name.equals("try_reserve_tenant_physical")&&count==1?null:name.equals("release_tenant_physical")&&count==1?false:f.replies.get(name);
  var physical=generation.reservePhysical(Duration.ofSeconds(1));assertEquals(2,f.calls.get("try_reserve_tenant_physical").get());assertTrue(physical.claimIdle());
  physical.releaseAfterClose();assertEquals(2,f.calls.get("release_tenant_physical").get());
  f.replies.put("release_tenant_pool",false);assertFalse(generation.releaseIfQuiescent());assertTrue(admission.nextIdleReclaim().isPresent());
  f.replies.put("release_tenant_pool",true);assertTrue(generation.releaseIfQuiescent());assertTrue(admission.nextIdleReclaim().isEmpty());
 }
 @Test void interruptedAdmissionRetryRetainsInterruptAndSanitizesDriverErrors()throws Exception {
  var f=new Fixture(true);var admission=f.admission();var generation=admission.reserveGeneration(f.binding(),Duration.ofSeconds(1));
  f.replies.put("try_reserve_tenant_physical",null);
  try{Thread.currentThread().interrupt();assertThrows(SQLException.class,()->generation.reservePhysical(Duration.ofSeconds(1)));assertTrue(Thread.currentThread().isInterrupted());}finally{Thread.interrupted();}
  for(String state:new String[]{"55P03","53300","42501"}){
   doThrow(new SQLException("private diagnostic canary",state)).when(f.source).getConnection();
   try{if(!state.equals("42501"))Thread.currentThread().interrupt();var failure=assertThrows(SQLException.class,()->admission.enterQueue(Duration.ofMillis(20)));assertEquals("Deployment tenant admission unavailable",failure.getMessage());assertNull(failure.getCause());}finally{Thread.interrupted();}
  }
 }
 @Test void missingRowsAndPhysicalBindFailureDoNotReturnAFalseSuccess()throws Exception {
  var f=new Fixture(false);var admission=f.admission();var generation=admission.reserveGeneration(f.binding(),Duration.ofSeconds(1));var physical=generation.reservePhysical(Duration.ofSeconds(1));
  var tenant=mock(Connection.class);when(tenant.prepareStatement(anyString())).thenThrow(new SQLException("private bind canary"));assertThrows(SQLException.class,()->physical.bind(tenant));
  var query=mock(PreparedStatement.class);var rows=mock(ResultSet.class);doReturn(query).when(f.connection).prepareStatement(anyString());when(query.executeQuery()).thenReturn(rows);when(rows.next()).thenReturn(false);
  assertThrows(SQLException.class,()->admission.enterQueue(Duration.ofSeconds(1)));verify(rows).close();verify(query).close();
 }
 @Test void unsafePoolShapesCannotRegisterADeploymentBudget()throws Exception {
  for(String shape:new String[]{"too-many","idle","slow"}){
   var f=new Fixture(false);if(shape.equals("too-many"))when(f.source.getMaximumPoolSize()).thenReturn(3);if(shape.equals("idle"))when(f.source.getMinimumIdle()).thenReturn(1);if(shape.equals("slow"))when(f.source.getConnectionTimeout()).thenReturn(2001L);
   assertThrows(SQLException.class,f::admission);verify(f.source,never()).getConnection();
  }
 }
 @Test void deniedPhysicalCapacityAndUnconfirmedClosureRemainBoundedAndKeepGenerationCharged()throws Exception {
  var f=new Fixture(true);var admission=f.admission();var generation=admission.reserveGeneration(f.binding(),Duration.ofSeconds(1));
  var physical=generation.reservePhysical(Duration.ofSeconds(1));
  f.replies.put("release_tenant_physical",false);long started=System.nanoTime();assertThrows(SQLException.class,physical::releaseAfterClose);assertTrue(Duration.ofNanos(System.nanoTime()-started).compareTo(Duration.ofSeconds(4))<0);
  assertTrue(admission.nextIdleReclaim().isPresent());assertFalse(f.calls.containsKey("release_tenant_pool"));
  f.replies.put("try_reserve_tenant_physical",null);assertThrows(SQLException.class,()->generation.reservePhysical(Duration.ofMillis(20)));
  assertTrue(admission.nextIdleReclaim().isPresent());
 }

}
