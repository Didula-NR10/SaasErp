package com.saaserp.erp.shared.tenant.infrastructure.credential;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import com.zaxxer.hikari.HikariDataSource;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.domain.TenantId;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JdbcRuntimeCredentialRepositoryTest {
 static final class Fixture {
  final HikariDataSource source=mock(HikariDataSource.class);final Connection connection=mock(Connection.class);
  final PreparedStatement query=mock(PreparedStatement.class);final ResultSet rows=mock(ResultSet.class);
  final TenantId tenant=new TenantId(UUID.randomUUID());final Instant expiry=Instant.now().plusSeconds(60);
  final CredentialBinding binding=new CredentialBinding(tenant,"hich_erp_test",CredentialBinding.Purpose.RUNTIME,1,expiry);
  final EncryptedCredential expected=new EncryptedCredential(binding,"unit",new byte[12],new byte[16]);
  final JdbcRuntimeCredentialRepository repository;
  Fixture()throws Exception {
   when(source.getMaximumPoolSize()).thenReturn(1);when(source.getConnectionTimeout()).thenReturn(1000L);when(source.getConnection()).thenReturn(connection);when(connection.getCatalog()).thenReturn("hich_erp_test");when(connection.prepareStatement(anyString())).thenReturn(query);when(query.executeQuery()).thenReturn(rows);when(rows.next()).thenReturn(true,false);when(rows.getLong("generation")).thenReturn(1L);when(rows.getTimestamp("expires_at")).thenReturn(Timestamp.from(expiry));when(rows.getString("key_version")).thenReturn("unit");when(rows.getBytes("nonce")).thenReturn(new byte[12]);when(rows.getBytes("ciphertext")).thenReturn(new byte[16]);when(rows.getString("state")).thenReturn("ACTIVE");
   repository=new JdbcRuntimeCredentialRepository(source,"hich_erp_test");
  }
 }
 @Test void currentEnvelopeComparisonRejectsEveryAuthenticatedFieldSubstitution()throws Exception {
  for(String field:new String[]{"generation","expiry","key","nonce","ciphertext","draining"}){
   var f=new Fixture();
   switch(field){case "generation"->when(f.rows.getLong("generation")).thenReturn(2L);case "expiry"->when(f.rows.getTimestamp("expires_at")).thenReturn(Timestamp.from(f.expiry.plusSeconds(1)));case "key"->when(f.rows.getString("key_version")).thenReturn("other");case "nonce"->{var bytes=new byte[12];bytes[0]=1;when(f.rows.getBytes("nonce")).thenReturn(bytes);}case "ciphertext"->{var bytes=new byte[16];bytes[0]=1;when(f.rows.getBytes("ciphertext")).thenReturn(bytes);}case "draining"->when(f.rows.getString("state")).thenReturn("DRAINING");default->throw new AssertionError();}
   assertFalse(f.repository.usable(f.expected,true));verify(f.connection).close();
  }
 }
 @Test void drainingEnvelopeIsUsableOnlyForExistingLeaseNotNewAdmission()throws Exception {
  var f=new Fixture();when(f.rows.getString("state")).thenReturn("DRAINING");assertTrue(f.repository.usable(f.expected,false));
  var wrongDatabase=new EncryptedCredential(new CredentialBinding(f.tenant,"hich_erp",CredentialBinding.Purpose.RUNTIME,1,f.expiry),"unit",new byte[12],new byte[16]);
  var migration=new EncryptedCredential(new CredentialBinding(f.tenant,"hich_erp_test",CredentialBinding.Purpose.MIGRATION,1,f.expiry),"unit",new byte[12],new byte[16]);
  clearInvocations(f.source);assertFalse(f.repository.usable(wrongDatabase,false));assertFalse(f.repository.usable(migration,false));verifyNoInteractions(f.source);
 }
 @Test void missingDuplicateAndMalformedRowsCannotSupplyAuthority()throws Exception {
  for(String mode:new String[]{"missing","duplicate","wrong-database","null-expiry","invalid-envelope"}){
   var f=new Fixture();if(mode.equals("missing"))when(f.rows.next()).thenReturn(false);
   if(mode.equals("duplicate"))when(f.rows.next()).thenReturn(true,true);
   if(mode.equals("wrong-database"))when(f.connection.getCatalog()).thenReturn("hich_erp");
   if(mode.equals("null-expiry"))when(f.rows.getTimestamp("expires_at")).thenReturn(null);
   if(mode.equals("invalid-envelope"))when(f.rows.getBytes("nonce")).thenReturn(new byte[1]);
   if(mode.equals("missing"))assertTrue(f.repository.active(f.tenant).isEmpty());else {var failure=assertThrows(IllegalStateException.class,()->f.repository.active(f.tenant));assertEquals("Runtime credential authority unavailable",failure.getMessage());assertNull(failure.getCause());}
   verify(f.connection).close();
  }
 }
 @Test void constructorRejectsWrongDatabaseNonHikariAndUnboundedPoolShapes()throws Exception {
  var f=new Fixture();assertThrows(IllegalArgumentException.class,()->new JdbcRuntimeCredentialRepository(f.source,"unapproved"));assertThrows(IllegalArgumentException.class,()->new JdbcRuntimeCredentialRepository(mock(javax.sql.DataSource.class),"hich_erp_test"));
  for(int maximum:new int[]{0,3}){when(f.source.getMaximumPoolSize()).thenReturn(maximum);assertThrows(IllegalArgumentException.class,()->new JdbcRuntimeCredentialRepository(f.source,"hich_erp_test"));}
  when(f.source.getMaximumPoolSize()).thenReturn(1);when(f.source.getMinimumIdle()).thenReturn(1);assertThrows(IllegalArgumentException.class,()->new JdbcRuntimeCredentialRepository(f.source,"hich_erp_test"));when(f.source.getMinimumIdle()).thenReturn(0);
  for(long timeout:new long[]{249,2001}){when(f.source.getConnectionTimeout()).thenReturn(timeout);assertThrows(IllegalArgumentException.class,()->new JdbcRuntimeCredentialRepository(f.source,"hich_erp_test"));}
 }
}
