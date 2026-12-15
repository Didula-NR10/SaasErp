package com.saaserp.erp.platform.tenancy.infrastructure;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import com.zaxxer.hikari.*;
import com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.*;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.infrastructure.credential.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JdbcTenantProvisioningStoreTest {
 static final class Fixture {
  final HikariDataSource consumer=mock(HikariDataSource.class),issuer=mock(HikariDataSource.class);
  final org.postgresql.core.BaseConnection connection=mock(org.postgresql.core.BaseConnection.class);
  final Map<String,ResultSet> rows=new HashMap<>();
  final JdbcCredentialKeys.Material runtime=mock(JdbcCredentialKeys.Material.class),migration=mock(JdbcCredentialKeys.Material.class);
  final Claim claim=new Claim(UUID.randomUUID(),UUID.randomUUID());
  final UUID attempt=UUID.randomUUID(),runtimeJob=UUID.randomUUID(),migrationJob=UUID.randomUUID();
  Fixture()throws Exception {
   for(var source:List.of(consumer,issuer)){
    when(source.getMaximumPoolSize()).thenReturn(1);when(source.getMinimumIdle()).thenReturn(0);when(source.getConnectionTimeout()).thenReturn(1000L);when(source.getConnection()).thenReturn(connection);when(source.getJdbcUrl()).thenReturn("jdbc:postgresql://localhost/hich_erp_test?sslmode=verify-full");when(source.getDataSourceProperties()).thenReturn(new Properties());when(source.getHikariPoolMXBean()).thenReturn(mock(HikariPoolMXBean.class));
   }
   when(issuer.getConnectionInitSql()).thenReturn(JdbcTenantProvisioningStore.ISSUER_INIT);
   when(connection.getAutoCommit()).thenReturn(true);when(connection.unwrap(org.postgresql.core.BaseConnection.class)).thenReturn(connection);when(connection.getTransactionState()).thenReturn(org.postgresql.core.TransactionState.IDLE);
   when(connection.createStatement()).thenAnswer(call->{var query=mock(Statement.class);var tls=mock(ResultSet.class);when(tls.next()).thenReturn(true);when(tls.getBoolean(1)).thenReturn(true);when(query.executeQuery(anyString())).thenReturn(tls);return query;});
   when(connection.prepareStatement(anyString())).thenAnswer(call->{String sql=call.getArgument(0);String name=sql.substring(sql.indexOf('.')+1,sql.indexOf('('));var query=mock(PreparedStatement.class);when(query.executeQuery()).thenAnswer(execute->row(name));return query;});
  }
  ResultSet row(String name)throws Exception {if(!rows.containsKey(name)){var r=mock(ResultSet.class);when(r.next()).thenReturn(!name.equals("maintenance_jobs")&&!name.equals("attempt_jobs"));rows.put(name,r);}return rows.get(name);}
  JdbcTenantProvisioningStore store(){return new JdbcTenantProvisioningStore(consumer,issuer,runtime,migration,(b,p)->{throw new AssertionError("No unapproved migration connection");});}
  void prepared()throws Exception {var r=row("prepare_tenant_attempt");when(r.getObject("id",UUID.class)).thenReturn(attempt);when(r.getLong("generation")).thenReturn(1L);when(r.getString("manifest_digest")).thenReturn(TenantProvisioningManifest.DIGEST);when(r.getObject("runtime_job",UUID.class)).thenReturn(runtimeJob);when(r.getObject("migration_job",UUID.class)).thenReturn(migrationJob);}
 }
 @Test void constructorRejectsUnsafePoolShapesBeforePrivilegedCheckout()throws Exception {
  for(String shape:new String[]{"null","maximum","idle","fast-timeout","slow-timeout","issuer-init"}){
   var f=new Fixture();if(shape.equals("maximum"))when(f.consumer.getMaximumPoolSize()).thenReturn(2);if(shape.equals("idle"))when(f.consumer.getMinimumIdle()).thenReturn(1);if(shape.equals("fast-timeout"))when(f.consumer.getConnectionTimeout()).thenReturn(249L);if(shape.equals("slow-timeout"))when(f.consumer.getConnectionTimeout()).thenReturn(2001L);if(shape.equals("issuer-init"))when(f.issuer.getConnectionInitSql()).thenReturn("RESET ALL");
   assertThrows(IllegalArgumentException.class,()->new JdbcTenantProvisioningStore(shape.equals("null")?null:f.consumer,f.issuer,f.runtime,f.migration,(b,p)->null));verify(f.issuer,never()).getConnection();
  }
 }
 @Test void defaultTransportRejectsInvalidUrlsDowngradesAndAlternateTrustProviders()throws Exception {
  for(String url:new String[]{"invalid","jdbc:postgresql://localhost/hich_erp_test","jdbc:postgresql://localhost/hich_erp_test?sslmode=disable","jdbc:postgresql://localhost/hich_erp_test?sslmode=verify-full&sslfactory=untrusted","jdbc:postgresql://localhost/hich_erp_test?sslmode=verify-full&sslhostnameverifier=untrusted"}){
   var f=new Fixture();when(f.issuer.getJdbcUrl()).thenReturn(url);var failure=assertThrows(IllegalStateException.class,f::store);assertNull(failure.getCause());verify(f.consumer,never()).getConnection();verify(f.connection,atLeastOnce()).close();
  }
 }
 @Test void issuerTransactionsAndUnencryptedTransportFailClosedDuringConstruction()throws Exception {
  for(String mode:new String[]{"transaction","busy","plaintext","no-tls-row","consumer-transaction"}){
   var f=new Fixture();
   if(mode.equals("transaction"))when(f.connection.getAutoCommit()).thenReturn(false);
   if(mode.equals("busy"))when(f.connection.getTransactionState()).thenReturn(org.postgresql.core.TransactionState.OPEN);
   if(mode.equals("plaintext")||mode.equals("no-tls-row")){
    var statement=mock(Statement.class);var rows=mock(ResultSet.class);when(f.connection.createStatement()).thenReturn(statement);when(statement.executeQuery(anyString())).thenReturn(rows);when(rows.next()).thenReturn(mode.equals("plaintext"));
   }
   if(mode.equals("consumer-transaction"))when(f.connection.getAutoCommit()).thenReturn(true,true,true,false);
   assertThrows(IllegalStateException.class,f::store);verify(f.connection,atLeastOnce()).close();
  }
 }
 @Test void unknownAssignmentsAndChangedMigrationBudgetsNeverAcquireMigrationCredentials()throws Exception {
  var f=new Fixture();try(var store=f.store()){
   var attempt=new Attempt(f.claim,UUID.randomUUID(),1);
   assertThrows(IllegalStateException.class,()->store.reconcile(attempt));assertThrows(IllegalStateException.class,()->store.finalizeAtomically(attempt));assertThrows(IllegalStateException.class,()->store.quarantine(attempt));assertThrows(IllegalStateException.class,()->store.fenceMigration(attempt));
   assertThrows(IllegalStateException.class,()->store.migrate(attempt,Duration.ofSeconds(19),Duration.ofSeconds(15)));assertThrows(IllegalStateException.class,()->store.migrate(attempt,Duration.ofSeconds(20),Duration.ofSeconds(14)));assertThrows(IllegalStateException.class,()->store.migrate(attempt,Duration.ofSeconds(20),Duration.ofSeconds(15)));
   assertEquals("JdbcTenantProvisioningStore[REDACTED]",store.toString());
  }
 }
 @Test void quarantineMissingRowsAndWrongManifestNeverCreateAnAssignment()throws Exception {
  for(String mode:new String[]{"quarantined","missing","manifest","generation"}){
   var f=new Fixture();f.prepared();if(mode.equals("quarantined"))when(f.row("tenant_claim_quarantined").getBoolean(1)).thenReturn(true);if(mode.equals("missing"))when(f.row("prepare_tenant_attempt").next()).thenReturn(false);if(mode.equals("manifest"))when(f.row("prepare_tenant_attempt").getString("manifest_digest")).thenReturn("unapproved");if(mode.equals("generation"))when(f.row("prepare_tenant_attempt").getLong("generation")).thenReturn(0L);
   try(var store=f.store()){var failure=assertThrows(RuntimeException.class,()->store.prepare(f.claim));if(mode.equals("quarantined"))assertInstanceOf(ClaimQuarantined.class,failure);else assertInstanceOf(IllegalStateException.class,failure);}
  }
 }
 @Test void stagedAndActiveJobsAreNotReissuedAndForgedAttemptMetadataIsRejected()throws Exception {
  for(var state:List.of(JdbcTenantCredentialControl.State.STAGED,JdbcTenantCredentialControl.State.ACTIVE)){
   var f=new Fixture();f.prepared();
   try(var credentials=mockConstruction(JdbcTenantCredentialControl.class,(control,context)->{when(control.boundedUntil(anyLong())).thenReturn(control);when(control.state(any())).thenReturn(state);} );var store=f.store()){
    var attempt=store.prepare(f.claim);assertEquals(f.attempt,attempt.id());verify(credentials.constructed().getFirst(),never()).binding(any());
    assertThrows(IllegalStateException.class,()->store.reconcile(new Attempt(new Claim(UUID.randomUUID(),UUID.randomUUID()),attempt.id(),attempt.generation())));
    when(f.row("inspect_tenant_attempt").next()).thenReturn(false);assertThrows(IllegalStateException.class,()->store.reconcile(attempt));
    when(f.row("finalize_tenant_activation").next()).thenReturn(false);assertThrows(IllegalStateException.class,()->store.finalizeAtomically(attempt));
   }
  }
 }
 @Test void uncertainRevocationBlocksFencingAndNeverReportsQuiescence()throws Exception {
  var f=new Fixture();f.prepared();
  try(var credentials=mockConstruction(JdbcTenantCredentialControl.class,(control,context)->{when(control.boundedUntil(anyLong())).thenReturn(control);when(control.state(any())).thenReturn(JdbcTenantCredentialControl.State.STAGED);when(control.revoke(any())).thenReturn(JdbcTenantCredentialControl.State.DRAINING);} );var store=f.store()){
   var attempt=store.prepare(f.claim);assertThrows(IllegalStateException.class,()->store.fenceMigration(attempt));
   verify(credentials.constructed().getFirst()).revoke(f.migrationJob);
  }
 }
}
