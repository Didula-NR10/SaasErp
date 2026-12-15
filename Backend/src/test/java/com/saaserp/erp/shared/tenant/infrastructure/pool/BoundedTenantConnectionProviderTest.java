package com.saaserp.erp.shared.tenant.infrastructure.pool;

import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import com.saaserp.erp.shared.tenant.application.*;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.domain.TenantId;
import static org.junit.jupiter.api.Assertions.*;
import java.lang.reflect.Proxy;

class BoundedTenantConnectionProviderTest {
 static final class Authority implements TenantRuntimeAuthority {
  final ConcurrentMap<TenantId,EncryptedCredential> active=new ConcurrentHashMap<>();
  final AtomicInteger opened=new AtomicInteger(),closed=new AtomicInteger();
  volatile boolean permitted=true;
  public Preparation prepare(TenantContext context){return remaining->authorize(context,remaining);}
  public Lease authorize(TenantContext context,Duration remaining){
   if(!permitted||!active.containsKey(context.tenantId()))throw new IllegalStateException();
   EncryptedCredential credential=active.get(context.tenantId());opened.incrementAndGet();
   return new Lease(){public EncryptedCredential credential(){return credential;}public boolean current(){return permitted&&active.get(context.tenantId())==credential;}public boolean active(){return current();}public void close(){closed.incrementAndGet();}};
  }
 }
 static final class Admission implements TenantConnectionAdmission {
  final AtomicInteger queued=new AtomicInteger(),generations=new AtomicInteger();
  volatile CredentialBinding reclaim;
  public Optional<Reclaim> nextIdleReclaim(){return reclaim==null?Optional.empty():Optional.of(new Reclaim(reclaim,1));}
  public Queue enterQueue(Duration remaining)throws SQLException{if(queued.incrementAndGet()>64){queued.decrementAndGet();throw new SQLException();}return ()->queued.decrementAndGet();}
  public Generation reserveGeneration(CredentialBinding b,Duration remaining)throws SQLException{
   if(generations.incrementAndGet()>25){generations.decrementAndGet();throw new SQLException();}
   return new Generation(){final AtomicBoolean freed=new AtomicBoolean();public Physical reservePhysical(Duration r){throw new UnsupportedOperationException();}public boolean releaseIfQuiescent(){if(freed.compareAndSet(false,true))generations.decrementAndGet();return true;}};
  }
 }
 static final class Factory implements TenantRuntimePool.Factory {
  final AtomicInteger created=new AtomicInteger(),closed=new AtomicInteger(),active=new AtomicInteger(),reclaimed=new AtomicInteger();
  volatile CountDownLatch reclaimBlock;
  final Map<Connection,AtomicBoolean> handed=new ConcurrentHashMap<>();
  volatile CountDownLatch block;
  volatile boolean fail;
  public TenantRuntimePool create(EncryptedCredential e,TenantConnectionAdmission.Generation a)throws SQLException{
   created.incrementAndGet();if(block!=null)try{block.await();}catch(InterruptedException x){Thread.currentThread().interrupt();throw new SQLException();}
   if(fail)throw new SQLException("Synthetic factory failure");
   return new TenantRuntimePool(){
    final List<Connection> localConnections=Collections.synchronizedList(new ArrayList<>());
    final AtomicInteger local=new AtomicInteger(),idle=new AtomicInteger();final AtomicBoolean retired=new AtomicBoolean(),done=new AtomicBoolean();
    public Connection acquire()throws SQLException{if(retired.get())throw new SQLException();idle.updateAndGet(n->Math.max(0,n-1));local.incrementAndGet();active.incrementAndGet();Connection c=(Connection)Proxy.newProxyInstance(Connection.class.getClassLoader(),new Class<?>[]{Connection.class},(proxy,method,args)->switch(method.getName()){
                        case "hashCode"->System.identityHashCode(proxy);
                        case "equals"->proxy==args[0];
                        case "toString"->"UnitConnection";
                        case "isClosed"->false;
                        default->null;
                    });AtomicBoolean released=new AtomicBoolean();handed.put(c,released);localConnections.add(c);return c;}
    void giveBack(Connection c,boolean keepIdle){AtomicBoolean released=handed.get(c);if(released!=null&&released.compareAndSet(false,true)){local.decrementAndGet();active.decrementAndGet();if(keepIdle)idle.incrementAndGet();}}
    public void release(Connection c){giveBack(c,true);}
    public void invalidate(Connection c){giveBack(c,false);}
    public void retire(){retired.set(true);}
    public boolean quiescent(){return local.get()==0;}
    public int reclaimIdle(int maximum){assertEquals(1,maximum);if(idle.getAndUpdate(n->Math.max(0,n-1))==0)return 0;reclaimed.incrementAndGet();if(reclaimBlock!=null)try{reclaimBlock.await();}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}return 1;}
    public void close(){if(done.compareAndSet(false,true)){closed.incrementAndGet();for(Connection c:localConnections)giveBack(c,false);}retired.set(true);}
   };
  }
 }
 static EncryptedCredential envelope(TenantId tenant,long generation){return new EncryptedCredential(new CredentialBinding(tenant,"hich_erp_test",CredentialBinding.Purpose.RUNTIME,generation,Instant.now().plusSeconds(3600)),"unit",new byte[12],new byte[16]);}
 static TenantId tenant(){return new TenantId(UUID.randomUUID());}
 static Connection borrow(BoundedTenantConnectionProvider p,TenantId t)throws SQLException{try(var scope=TenantContextHolder.bind(new TenantContext(t))){return p.getConnection(t.toString());}}
 static void await(java.util.function.BooleanSupplier done)throws Exception{long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);while(!done.getAsBoolean()&&System.nanoTime()<end)Thread.sleep(5);assertTrue(done.getAsBoolean());}

 @Test void unknownOrMismatchedTenantCannotSelectPoolAndNoFallbackIsCreated()throws Exception{
  var a=new Authority();var b=tenant();var admission=new Admission();var f=new Factory();try(var p=new BoundedTenantConnectionProvider(a,admission,f)){
   assertThrows(IllegalStateException.class,()->p.getConnection(b.toString()));
   try(var scope=TenantContextHolder.bind(new TenantContext(b))){assertThrows(SQLException.class,()->p.getConnection(tenant().toString()));assertThrows(SQLException.class,()->p.getConnection(b.toString()));}
   assertEquals(0,f.created.get());assertEquals(0,admission.generations.get());assertThrows(SQLException.class,p::getAnyConnection);
  }
 }
 @Test void trustedAuthorityMustRemainCurrentAndMigrationCredentialsAreRejected()throws Exception{
  var a=new Authority();var t=tenant();var good=envelope(t,1);var bad=new EncryptedCredential(new CredentialBinding(t,"hich_erp_test",CredentialBinding.Purpose.MIGRATION,1,Instant.now().plusSeconds(60)),"unit",new byte[12],new byte[16]);
  a.active.put(t,bad);var f=new Factory();try(var p=new BoundedTenantConnectionProvider(a,new Admission(),f)){assertThrows(SQLException.class,()->borrow(p,t));assertEquals(a.opened.get(),a.closed.get());a.active.put(t,good);a.permitted=false;assertThrows(SQLException.class,()->borrow(p,t));assertEquals(0,f.created.get());}
 }
 @Test void concurrentColdRequestsCreateExactlyOnePoolAndKeepConnectionsTenantPinned()throws Exception{
  var a=new Authority();var t=tenant();a.active.put(t,envelope(t,1));var f=new Factory();var admission=new Admission();
  try(var p=new BoundedTenantConnectionProvider(a,admission,f);var threads=Executors.newFixedThreadPool(16)){
   List<Callable<Void>> requests=new ArrayList<>();for(int i=0;i<40;i++)requests.add(()->{Connection c=borrow(p,t);p.releaseConnection(t.toString(),c);return null;});for(var task:threads.invokeAll(requests))task.get();
   assertEquals(1,f.created.get());assertEquals(0,f.active.get());await(()->a.opened.get()==a.closed.get());
  }assertEquals(0,admission.generations.get());assertEquals(1,f.closed.get());
 }
 @Test void rotationClosesOldGenerationAfterItsBorrowersAndNeverReusesItsPool()throws Exception{
  var a=new Authority();var t=tenant();a.active.put(t,envelope(t,1));var f=new Factory();var admission=new Admission();try(var p=new BoundedTenantConnectionProvider(a,admission,f)){
   Connection old=borrow(p,t);a.active.put(t,envelope(t,2));Connection fresh=borrow(p,t);assertEquals(2,f.created.get());assertEquals(2,admission.generations.get());
   assertThrows(SQLException.class,()->p.releaseConnection(t.toString(),old));p.releaseConnection(t.toString(),fresh);assertEquals(1,f.closed.get());assertEquals(1,admission.generations.get());
  }assertEquals(0,admission.generations.get());
 }
 @Test void twentySixthColdGenerationEvictsOnlyIdlePool()throws Exception{
  var a=new Authority();var f=new Factory();var admission=new Admission();try(var p=new BoundedTenantConnectionProvider(a,admission,f)){
   for(int i=0;i<26;i++){TenantId t=tenant();a.active.put(t,envelope(t,1));Connection c=borrow(p,t);p.releaseConnection(t.toString(),c);}
   assertEquals(26,f.created.get());assertEquals(1,f.closed.get());assertEquals(25,admission.generations.get());
  }assertEquals(0,admission.generations.get());
 }
 @Test void fullLiveGenerationBudgetFailsWithoutEvictingActiveWork()throws Exception{
  var a=new Authority();var f=new Factory();var admission=new Admission();var held=new HashMap<TenantId,Connection>();try(var p=new BoundedTenantConnectionProvider(a,admission,f)){
   for(int i=0;i<25;i++){TenantId t=tenant();a.active.put(t,envelope(t,1));held.put(t,borrow(p,t));}
   TenantId extra=tenant();a.active.put(extra,envelope(extra,1));assertThrows(SQLException.class,()->borrow(p,extra));assertEquals(25,f.created.get());assertEquals(0,f.closed.get());
   for(var e:held.entrySet())p.releaseConnection(e.getKey().toString(),e.getValue());
  }
 }
 @Test void factoryFailureClosesAuthorityAndReturnsUnusedGenerationCapacity()throws Exception{
  var a=new Authority();var t=tenant();a.active.put(t,envelope(t,1));var f=new Factory();f.fail=true;var admission=new Admission();try(var p=new BoundedTenantConnectionProvider(a,admission,f)){
   assertThrows(SQLException.class,()->borrow(p,t));await(()->admission.generations.get()==0);await(()->a.opened.get()==a.closed.get());f.fail=false;Connection c=borrow(p,t);p.releaseConnection(t.toString(),c);
  }
 }
 @Test void timedOutCreationCannotLeakLateConnectionOrSurviveShutdown()throws Exception{
  var a=new Authority();var t=tenant();a.active.put(t,envelope(t,1));var f=new Factory();f.block=new CountDownLatch(1);var admission=new Admission();var p=new BoundedTenantConnectionProvider(a,admission,f);
  long start=System.nanoTime();assertThrows(SQLException.class,()->borrow(p,t));assertTrue(Duration.ofNanos(System.nanoTime()-start).toMillis()<3000);p.close();f.block.countDown();await(()->a.opened.get()==a.closed.get());await(()->admission.generations.get()==0);assertEquals(1,f.closed.get());assertThrows(SQLException.class,()->borrow(p,t));
 }
 @Test void mismatchedReleaseInvalidatesOnlyItsOwnedLeaseAndDoubleReleaseRejects()throws Exception{
  var a=new Authority();var t=tenant();a.active.put(t,envelope(t,1));var f=new Factory();try(var p=new BoundedTenantConnectionProvider(a,new Admission(),f)){
   Connection c=borrow(p,t);assertThrows(SQLException.class,()->p.releaseConnection(tenant().toString(),c));assertEquals(0,f.active.get());assertThrows(SQLException.class,()->p.releaseConnection(t.toString(),c));assertFalse(p.supportsAggressiveRelease());assertSame(p,p.unwrap(BoundedTenantConnectionProvider.class));
  }
 }
 @Test void shutdownAbortsOwnedSessionsAndClosesAuthorityOnlyAfterConfirmedPhysicalClosure()throws Exception{
  var a=new Authority();var t=tenant();a.active.put(t,envelope(t,1));var f=new Factory();var admission=new Admission();var p=new BoundedTenantConnectionProvider(a,admission,f);
  Connection first=borrow(p,t),second=borrow(p,t);assertEquals(2,f.active.get());p.close();p.close();await(p::isLocallyDrained);
  assertEquals(0,f.active.get());assertEquals(a.opened.get(),a.closed.get());assertEquals(0,admission.generations.get());assertThrows(SQLException.class,()->p.releaseConnection(t.toString(),first));
 }

 @Test void idleReclaimNeverTouchesBorrowersOrReleasesGenerationAdmission()throws Exception{
  var a=new Authority();var t=tenant();var credential=envelope(t,1);a.active.put(t,credential);var admission=new Admission();admission.reclaim=credential.binding();var factory=new Factory();
  try(var p=new BoundedTenantConnectionProvider(a,admission,factory)){
   var held=borrow(p,t);p.reclaimIdleReservations();assertEquals(0,factory.reclaimed.get());
   p.releaseConnection(t.toString(),held);p.reclaimIdleReservations();assertEquals(1,factory.reclaimed.get());assertEquals(1,admission.generations.get());
   var fresh=borrow(p,t);p.releaseConnection(t.toString(),fresh);assertEquals(1,factory.created.get());
  }
 }
 @Test void mixedActiveAndIdlePoolReclaimsOnlyIdleOwnership()throws Exception{
  var a=new Authority();var t=tenant();var credential=envelope(t,1);a.active.put(t,credential);var admission=new Admission();admission.reclaim=credential.binding();var factory=new Factory();
  try(var p=new BoundedTenantConnectionProvider(a,admission,factory)){
   var active=borrow(p,t);var idle=borrow(p,t);p.releaseConnection(t.toString(),idle);
   p.reclaimIdleReservations();assertEquals(1,factory.reclaimed.get());assertEquals(1,factory.active.get());assertFalse(active.isClosed());
   p.releaseConnection(t.toString(),active);assertEquals(0,factory.active.get());
  }
 }
 @Test void checkoutWaitsForIdleReclaimWithoutRacingPhysicalOwnership()throws Exception{
  var a=new Authority();var t=tenant();var credential=envelope(t,1);a.active.put(t,credential);var admission=new Admission();admission.reclaim=credential.binding();var factory=new Factory();factory.reclaimBlock=new CountDownLatch(1);
  try(var p=new BoundedTenantConnectionProvider(a,admission,factory);var tasks=Executors.newFixedThreadPool(2)){
   var old=borrow(p,t);p.releaseConnection(t.toString(),old);
   var reclaim=tasks.submit(p::reclaimIdleReservations);await(()->factory.reclaimed.get()==1);
   var checkout=tasks.submit(()->borrow(p,t));Thread.sleep(50);assertFalse(checkout.isDone());
   factory.reclaimBlock.countDown();reclaim.get(2,TimeUnit.SECONDS);var fresh=checkout.get(2,TimeUnit.SECONDS);p.releaseConnection(t.toString(),fresh);
  }finally{factory.reclaimBlock.countDown();}
 }

 @Test void missingSqlStateFromControlTimeoutIsSanitizedInsteadOfThrowingNullPointer()throws Exception{
  var source=org.mockito.Mockito.mock(com.zaxxer.hikari.HikariDataSource.class);
  org.mockito.Mockito.when(source.getMaximumPoolSize()).thenReturn(1);org.mockito.Mockito.when(source.getMinimumIdle()).thenReturn(0);org.mockito.Mockito.when(source.getConnectionTimeout()).thenReturn(1000L);
  var connection=org.mockito.Mockito.mock(Connection.class);var statement=org.mockito.Mockito.mock(PreparedStatement.class);var rows=org.mockito.Mockito.mock(ResultSet.class);
  org.mockito.Mockito.when(source.getConnection()).thenReturn(connection,connection).thenThrow(new SQLException("Restricted diagnostic canary"));
  org.mockito.Mockito.when(connection.prepareStatement(org.mockito.ArgumentMatchers.anyString())).thenReturn(statement);org.mockito.Mockito.when(statement.executeQuery()).thenReturn(rows);org.mockito.Mockito.when(rows.next()).thenReturn(true);
  var admission=new JdbcTenantConnectionAdmission(source,UUID.randomUUID(),8,4,1);
  var failure=assertThrows(SQLException.class,()->admission.enterQueue(Duration.ofSeconds(2)));
  assertEquals("Deployment tenant admission unavailable",failure.getMessage());assertNull(failure.getCause());
 }

 @Test void releaseFailureAndBothCleanupFailuresRemainSanitizedAndReturnBorrowerAccounting()throws Exception{
  var t=tenant();var credential=envelope(t,1);var lease=org.mockito.Mockito.mock(TenantRuntimeAuthority.Lease.class);
  org.mockito.Mockito.when(lease.credential()).thenReturn(credential);
  org.mockito.Mockito.when(lease.activeAndCurrent()).thenReturn(true);org.mockito.Mockito.when(lease.current()).thenReturn(true);
  org.mockito.Mockito.doThrow(new IllegalStateException("private authority canary")).when(lease).close();
  TenantRuntimeAuthority authority=context->remaining->lease;
  var pool=org.mockito.Mockito.mock(TenantRuntimePool.class);var connection=org.mockito.Mockito.mock(Connection.class);
  org.mockito.Mockito.when(pool.acquire()).thenReturn(connection);org.mockito.Mockito.when(pool.quiescent()).thenReturn(true);
  org.mockito.Mockito.doThrow(new SQLException("private pool canary")).when(pool).release(connection);
  org.mockito.Mockito.doThrow(new IllegalStateException("private invalidation canary")).when(pool).invalidate(connection);
  var admission=new Admission();
  try(var provider=new BoundedTenantConnectionProvider(authority,admission,(c,g)->pool)){
   var borrowed=borrow(provider,t);
   var failure=assertThrows(SQLException.class,()->provider.releaseConnection(t.toString(),borrowed));
   assertEquals("Tenant connection admission rejected",failure.getMessage());assertNull(failure.getCause());
   assertEquals(2,failure.getSuppressed().length);
   for(var suppressed:failure.getSuppressed())assertEquals("Tenant connection admission rejected",suppressed.getMessage());
   provider.retire(t,1);assertEquals(0,admission.generations.get());
   org.mockito.Mockito.verify(lease).close();org.mockito.Mockito.verify(pool).invalidate(connection);
  }
 }
 @Test void failedRetirementOfLateCreatedPoolRetainsOwnershipUntilCloseCanBeConfirmed()throws Exception{
  var a=new Authority();var t=tenant();a.active.put(t,envelope(t,1));var admission=new Admission();
  var entered=new CountDownLatch(1);var unblock=new CountDownLatch(1);var pool=org.mockito.Mockito.mock(TenantRuntimePool.class);
  org.mockito.Mockito.when(pool.quiescent()).thenReturn(true);
  org.mockito.Mockito.doThrow(new IllegalStateException("synthetic retirement failure")).when(pool).retire();
  var closeCalls=new AtomicInteger();
  org.mockito.Mockito.doAnswer(call->{if(closeCalls.incrementAndGet()==1)throw new IllegalStateException("synthetic close failure");return null;}).when(pool).close();
  var provider=new BoundedTenantConnectionProvider(a,admission,(c,g)->{entered.countDown();try{unblock.await();}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new SQLException();}return pool;});
  try(var threads=Executors.newSingleThreadExecutor()){
   var checkout=threads.submit(()->assertThrows(SQLException.class,()->borrow(provider,t)));
   assertTrue(entered.await(2,TimeUnit.SECONDS));provider.close();unblock.countDown();checkout.get(3,TimeUnit.SECONDS);
   await(()->closeCalls.get()==1);assertEquals(1,admission.generations.get());
   provider.close();await(provider::isLocallyDrained);assertEquals(0,admission.generations.get());
   assertEquals(a.opened.get(),a.closed.get());assertTrue(closeCalls.get()>=2);
  }finally{unblock.countDown();provider.close();}
 }

 @Test void invalidNullExpiredAndWrongTenantAuthorityNeverCreatesPhysicalPools()throws Exception{
  for(String mode:new String[]{"null-lease","null-credential","expired","wrong-tenant","inactive"}){
   var tenant=tenant();var lease=org.mockito.Mockito.mock(TenantRuntimeAuthority.Lease.class);
   var credential=envelope(mode.equals("wrong-tenant")?tenant():tenant,1);
   if(mode.equals("expired"))credential=new EncryptedCredential(new CredentialBinding(tenant,"hich_erp_test",CredentialBinding.Purpose.RUNTIME,1,Instant.now().minusSeconds(1)),"unit",new byte[12],new byte[16]);
   org.mockito.Mockito.when(lease.credential()).thenReturn(mode.equals("null-credential")?null:credential);org.mockito.Mockito.when(lease.activeAndCurrent()).thenReturn(!mode.equals("inactive"));
   TenantRuntimeAuthority authority=context->remaining->mode.equals("null-lease")?null:lease;var admission=new Admission();var factory=new Factory();
   try(var provider=new BoundedTenantConnectionProvider(authority,admission,factory)){assertThrows(SQLException.class,()->borrow(provider,tenant));await(()->admission.queued.get()==0);assertEquals(0,factory.created.get());assertEquals(0,admission.generations.get());}
   if(!mode.equals("null-lease"))org.mockito.Mockito.verify(lease).close();
  }
 }

 @Test void changedKeyNonceOrCiphertextCannotReplaceALiveGenerationPool()throws Exception{
  for(String changed:new String[]{"key","nonce","ciphertext"}){
   var authority=new Authority();var tenant=tenant();var original=envelope(tenant,1);authority.active.put(tenant,original);var admission=new Admission();var factory=new Factory();
   try(var provider=new BoundedTenantConnectionProvider(authority,admission,factory)){
    var held=borrow(provider,tenant);var nonce=original.nonce();var ciphertext=original.ciphertext();if(changed.equals("nonce"))nonce[0]^=1;if(changed.equals("ciphertext"))ciphertext[0]^=1;
    authority.active.put(tenant,new EncryptedCredential(original.binding(),changed.equals("key")?"rotated":original.keyVersion(),nonce,ciphertext));
    assertThrows(SQLException.class,()->borrow(provider,tenant));assertEquals(1,factory.created.get());assertEquals(1,factory.active.get());assertEquals(1,admission.generations.get());
    assertThrows(SQLException.class,()->provider.releaseConnection(tenant.toString(),held));await(()->admission.generations.get()==0);assertEquals(0,factory.active.get());assertEquals(1,factory.closed.get());
   }
   await(()->authority.opened.get()==authority.closed.get());
  }
 }

}
