package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.sql.SQLException;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import com.saaserp.erp.shared.tenant.application.*;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.domain.TenantId;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FencedRuntimeCredentialAuthorityTest {
 static final Instant NOW=Instant.parse("2026-12-01T00:00:00Z");
 static final class Fence implements TenantOperationFence {
  final AtomicInteger closed=new AtomicInteger(),checks=new AtomicInteger();volatile boolean valid=true;
  public Preparation prepare(TenantContext context){return remaining->acquire(context,remaining);}
  public Lease acquire(TenantContext context,Duration remaining){return new Lease(){boolean done;public boolean current(){checks.incrementAndGet();return valid&&!done;}public void close(){if(!done){done=true;closed.incrementAndGet();}}};}
 }
 static final class Repository implements RuntimeCredentialRepository {
  EncryptedCredential stored;volatile boolean active=true,draining;final AtomicInteger reads=new AtomicInteger();
  public Optional<EncryptedCredential> active(TenantId tenant){reads.incrementAndGet();return active?Optional.ofNullable(stored):Optional.empty();}
  public boolean usable(EncryptedCredential expected,boolean requireActive){return stored!=null&&stored.binding().equals(expected.binding())&&stored.keyVersion().equals(expected.keyVersion())&&Arrays.equals(stored.nonce(),expected.nonce())&&Arrays.equals(stored.ciphertext(),expected.ciphertext())&&(active||(!requireActive&&draining));}
 }
 static EncryptedCredential issue(TenantCredentialCipher cipher,TenantId tenant){return new TenantCredentialIssuer(cipher).issue(new CredentialBinding(tenant,"hich_erp_test",CredentialBinding.Purpose.RUNTIME,1,NOW.plusSeconds(3600))).envelope();}
 @Test void verifiedFencePrecedesCredentialReadsAndMissingDataNeverFallsBack()throws Exception{
  var keys=new TenantCredentialCipherTest.Keys("hich_erp_test",CredentialBinding.Purpose.RUNTIME);var cipher=new TenantCredentialCipher(keys,Clock.fixed(NOW,ZoneOffset.UTC));var fence=new Fence();var repository=new Repository();var authority=new FencedRuntimeCredentialAuthority(fence,repository,cipher);var context=new TenantContext(new TenantId(UUID.randomUUID()));
  fence.valid=false;assertThrows(IllegalStateException.class,()->authority.authorize(context,Duration.ofSeconds(2)));assertEquals(0,repository.reads.get());assertEquals(1,fence.closed.get());
  fence.valid=true;assertThrows(IllegalStateException.class,()->authority.authorize(context,Duration.ofSeconds(2)));assertEquals(2,fence.closed.get());
 }
 @Test void activeAndDrainingAreDistinctAndRevokedGenerationStopsExistingUse()throws Exception{
  var keys=new TenantCredentialCipherTest.Keys("hich_erp_test",CredentialBinding.Purpose.RUNTIME);var cipher=new TenantCredentialCipher(keys,Clock.fixed(NOW,ZoneOffset.UTC));var fence=new Fence();var repository=new Repository();var tenant=new TenantId(UUID.randomUUID());repository.stored=issue(cipher,tenant);
  var authority=new FencedRuntimeCredentialAuthority(fence,repository,cipher);try(var lease=authority.authorize(new TenantContext(tenant),Duration.ofSeconds(2))){
   assertTrue(lease.active());assertTrue(lease.current());repository.active=false;repository.draining=true;assertFalse(lease.active());assertTrue(lease.current());repository.draining=false;assertFalse(lease.current());
  }assertEquals(1,fence.closed.get());
 }
 @Test void ciphertextAndTenantSubstitutionAreRejectedBeforePoolReuse()throws Exception{
  var keys=new TenantCredentialCipherTest.Keys("hich_erp_test",CredentialBinding.Purpose.RUNTIME);var cipher=new TenantCredentialCipher(keys,Clock.fixed(NOW,ZoneOffset.UTC));var fence=new Fence();var repository=new Repository();var tenant=new TenantId(UUID.randomUUID());repository.stored=issue(cipher,new TenantId(UUID.randomUUID()));var authority=new FencedRuntimeCredentialAuthority(fence,repository,cipher);
  assertThrows(IllegalStateException.class,()->authority.authorize(new TenantContext(tenant),Duration.ofSeconds(2)));
  var valid=issue(cipher,tenant);byte[] changed=valid.ciphertext();changed[0]^=1;repository.stored=new EncryptedCredential(valid.binding(),valid.keyVersion(),valid.nonce(),changed);
  assertThrows(IllegalStateException.class,()->authority.authorize(new TenantContext(tenant),Duration.ofSeconds(2)));assertEquals(2,fence.closed.get());
 }
 @Test void keyRevocationAndCurrentPrincipalRevocationInvalidateCachedAuthority()throws Exception{
  var keys=new TenantCredentialCipherTest.Keys("hich_erp_test",CredentialBinding.Purpose.RUNTIME);var cipher=new TenantCredentialCipher(keys,Clock.fixed(NOW,ZoneOffset.UTC));var fence=new Fence();var repository=new Repository();var tenant=new TenantId(UUID.randomUUID());repository.stored=issue(cipher,tenant);var authority=new FencedRuntimeCredentialAuthority(fence,repository,cipher);
  try(var lease=authority.authorize(new TenantContext(tenant),Duration.ofSeconds(2))){keys.material.clear();assertFalse(lease.active());assertFalse(lease.current());}
  keys.rotate("v2");repository.stored=issue(cipher,tenant);try(var lease=authority.authorize(new TenantContext(tenant),Duration.ofSeconds(2))){fence.valid=false;assertFalse(lease.current());}
 }
 @Test void replacingStoredCiphertextInvalidatesAnAlreadyBorrowedAuthority()throws Exception{
  var keys=new TenantCredentialCipherTest.Keys("hich_erp_test",CredentialBinding.Purpose.RUNTIME);var cipher=new TenantCredentialCipher(keys,Clock.fixed(NOW,ZoneOffset.UTC));var fence=new Fence();var repository=new Repository();var tenant=new TenantId(UUID.randomUUID());repository.stored=issue(cipher,tenant);var authority=new FencedRuntimeCredentialAuthority(fence,repository,cipher);
  try(var lease=authority.authorize(new TenantContext(tenant),Duration.ofSeconds(2))){
   var valid=repository.stored;byte[] changed=valid.ciphertext();changed[0]^=1;repository.stored=new EncryptedCredential(valid.binding(),valid.keyVersion(),valid.nonce(),changed);
   assertFalse(lease.current());assertFalse(lease.active());
  }
 }
 @Test void combinedBorrowValidationChecksOneFreshFenceAndRejectsDrain()throws Exception{
  var keys=new TenantCredentialCipherTest.Keys("hich_erp_test",CredentialBinding.Purpose.RUNTIME);var cipher=new TenantCredentialCipher(keys,Clock.fixed(NOW,ZoneOffset.UTC));var fence=new Fence();var repository=new Repository();var tenant=new TenantId(UUID.randomUUID());repository.stored=issue(cipher,tenant);
  var authority=new FencedRuntimeCredentialAuthority(fence,repository,cipher);
  try(var lease=authority.authorize(new TenantContext(tenant),Duration.ofSeconds(2))){
   int before=fence.checks.get();assertTrue(lease.activeAndCurrent());assertEquals(before+1,fence.checks.get());
   repository.active=false;repository.draining=true;assertFalse(lease.activeAndCurrent());assertTrue(lease.current());
   repository.active=true;fence.valid=false;assertFalse(lease.activeAndCurrent());
  }
 }
 @Test void runtimeAssemblyRejectsMigrationKeyAuthority()throws Exception{
  var cipher=new TenantCredentialCipher(new TenantCredentialCipherTest.Keys("hich_erp_test",CredentialBinding.Purpose.MIGRATION),Clock.fixed(NOW,ZoneOffset.UTC));
  assertThrows(IllegalArgumentException.class,()->new FencedRuntimeCredentialAuthority(new Fence(),new Repository(),cipher));
 }
 @Test void privilegedControlAndRepositoryErrorsNeverExposeDriverDiagnostics()throws Exception{
  String canary=UUID.randomUUID().toString();var unavailable=mock(com.zaxxer.hikari.HikariDataSource.class);when(unavailable.getMaximumPoolSize()).thenReturn(1);when(unavailable.getMinimumIdle()).thenReturn(0);when(unavailable.getConnectionTimeout()).thenReturn(2000L);when(unavailable.getConnection()).thenThrow(new SQLException(canary));
  var control=new JdbcTenantCredentialControl(unavailable);for(Runnable action:List.<Runnable>of(()->control.state(UUID.randomUUID()),()->control.activate(UUID.randomUUID()),()->control.revoke(UUID.randomUUID()),()->control.binding(UUID.randomUUID()))){var failure=assertThrows(IllegalStateException.class,action::run);assertFalse(failure.getMessage().contains(canary),"Diagnostic must be redacted");assertNull(failure.getCause());}
  var repo=new JdbcRuntimeCredentialRepository(unavailable,"hich_erp_test");var failure=assertThrows(IllegalStateException.class,()->repo.active(new TenantId(UUID.randomUUID())));assertFalse(failure.getMessage().contains(canary));assertNull(failure.getCause());
 }
 @Test void fixtureColdStartupRetryNeverBypassesIdentityVerification()throws Exception{
  var source=mock(com.zaxxer.hikari.HikariDataSource.class);var connection=mock(java.sql.Connection.class);var checks=new AtomicInteger();
  when(source.getConnection()).thenThrow(new java.sql.SQLTransientConnectionException("Cold test driver")).thenReturn(connection);
  TenantCredentialDatabaseFixture.awaitVerifiedSetup(source,c->{assertSame(connection,c);checks.incrementAndGet();});assertEquals(1,checks.get());verify(source,times(2)).getConnection();
  var rejectedSource=mock(com.zaxxer.hikari.HikariDataSource.class);when(rejectedSource.getConnection()).thenReturn(connection);
  assertThrows(SQLException.class,()->TenantCredentialDatabaseFixture.awaitVerifiedSetup(rejectedSource,c->{throw new SQLException("Isolated identity rejected");}));
  verify(rejectedSource,times(1)).getConnection();
 }

}
