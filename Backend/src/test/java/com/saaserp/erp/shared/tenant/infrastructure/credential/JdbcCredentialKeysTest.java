package com.saaserp.erp.shared.tenant.infrastructure.credential;
import java.sql.*;
import org.junit.jupiter.api.Test;
import com.saaserp.erp.shared.tenant.application.credential.CredentialBinding;
import org.postgresql.core.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JdbcCredentialKeysTest {
 @Test void nonceIssuanceRequiresCorrectDatabaseIdleAutocommitDurabilityAndExactNonceShape()throws Exception {
  for(String mode:new String[]{"database","transaction","busy","missing-settings","unsafe-settings","missing-nonce","null-nonce","short-nonce","transaction-after-counter"}) {
   var source=mock(javax.sql.DataSource.class);var connection=mock(BaseConnection.class);var settings=mock(Statement.class);var durable=mock(ResultSet.class);var query=mock(PreparedStatement.class);var nonce=mock(ResultSet.class);
   when(source.getConnection()).thenReturn(connection);when(connection.getCatalog()).thenReturn(mode.equals("database")?"hich_erp":"hich_erp_test");when(connection.getAutoCommit()).thenReturn(!mode.equals("transaction"));when(connection.unwrap(BaseConnection.class)).thenReturn(connection);when(connection.getTransactionState()).thenReturn(mode.equals("busy")?TransactionState.OPEN:TransactionState.IDLE);
   if(mode.equals("transaction-after-counter"))when(connection.getTransactionState()).thenReturn(TransactionState.IDLE,TransactionState.OPEN);
   when(connection.createStatement()).thenReturn(settings);when(settings.executeQuery(anyString())).thenReturn(durable);when(durable.next()).thenReturn(!mode.equals("missing-settings"));when(durable.getBoolean(1)).thenReturn(!mode.equals("unsafe-settings"));
   when(connection.prepareStatement(anyString())).thenReturn(query);when(query.executeQuery()).thenReturn(nonce);when(nonce.next()).thenReturn(!mode.equals("missing-nonce"));when(nonce.getBytes(1)).thenReturn(mode.equals("null-nonce")?null:new byte[mode.equals("short-nonce")?11:12]);
   var keys=new JdbcCredentialKeys("hich_erp_test",CredentialBinding.Purpose.RUNTIME,mock(JdbcCredentialKeys.Material.class),source);
   var failure=assertThrows(IllegalStateException.class,()->keys.reserveNonce("unit"));assertEquals("Credential nonce unavailable",failure.getMessage());assertNull(failure.getCause());verify(connection).close();
   if(java.util.Set.of("database","transaction","busy","missing-settings","unsafe-settings").contains(mode))verify(connection,never()).prepareStatement(anyString());else{verify(query).close();verify(nonce).close();}
  }
 }
 @Test void keyProviderScopeAndMaterialDelegationDoNotFallBackAcrossDatabaseOrPurpose() {
  var material=mock(JdbcCredentialKeys.Material.class);var source=mock(javax.sql.DataSource.class);var key=mock(javax.crypto.SecretKey.class);when(material.activeVersion()).thenReturn("unit");when(material.resolve("unit")).thenReturn(key);
  var keys=new JdbcCredentialKeys("hich_erp_test",CredentialBinding.Purpose.RUNTIME,material,source);assertEquals("hich_erp_test",keys.database());assertEquals(CredentialBinding.Purpose.RUNTIME,keys.purpose());assertEquals("unit",keys.activeVersion());assertSame(key,keys.resolve("unit"));assertEquals("JdbcCredentialKeys[REDACTED]",keys.toString());
  assertThrows(IllegalArgumentException.class,()->new JdbcCredentialKeys("unapproved",CredentialBinding.Purpose.RUNTIME,material,source));
  assertThrows(NullPointerException.class,()->new JdbcCredentialKeys("hich_erp_test",null,material,source));assertThrows(NullPointerException.class,()->new JdbcCredentialKeys("hich_erp_test",CredentialBinding.Purpose.RUNTIME,null,source));
 }
}
