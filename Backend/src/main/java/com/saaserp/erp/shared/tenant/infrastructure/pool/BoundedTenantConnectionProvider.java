package com.saaserp.erp.shared.tenant.infrastructure.pool;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import com.saaserp.erp.shared.tenant.application.*;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.domain.TenantId;
import org.hibernate.engine.jdbc.connections.spi.MultiTenantConnectionProvider;
import org.hibernate.service.UnknownUnwrapTypeException;

/** Dormant tenant-only persistence unit. No Spring registration or shared-credential constructor. */
public final class BoundedTenantConnectionProvider implements MultiTenantConnectionProvider<String>, AutoCloseable {
    public static final int MAX_GENERATIONS=25, MAX_CONNECTIONS_PER_COMPANY=8, MAX_QUEUED=64;
    public static final Duration ACQUISITION=Duration.ofSeconds(2);
    private final Clock clock;
    private final TenantRuntimeAuthority authority;
    private final TenantConnectionAdmission admission;
    private final TenantRuntimePool.Factory factory;
    private final Map<CredentialBinding,Entry> pools=new LinkedHashMap<>();
    private final Map<Connection,Borrowed> leases=Collections.synchronizedMap(new IdentityHashMap<>());
    private final Semaphore waiting=new Semaphore(MAX_QUEUED,true);
    private final ThreadPoolExecutor workers=new ThreadPoolExecutor(24,24,0,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(40),r->{Thread t=new Thread(r,"tenant-admission");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    private final AtomicBoolean closed=new AtomicBoolean();
    private final ScheduledExecutorService reclaimer=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"tenant-idle-reclaim");t.setDaemon(true);return t;});
    private static final class Entry {
        final CredentialBinding binding;
        final EncryptedCredential credential;
        final CompletableFuture<TenantRuntimePool> pool=new CompletableFuture<>();
        volatile TenantConnectionAdmission.Generation generation;
        volatile boolean retired;
        boolean reclaiming;
        int borrowers;
        int acquiring;
        Entry(EncryptedCredential credential){this.binding=credential.binding();this.credential=credential;}
    }
    private record Borrowed(Entry entry,TenantRuntimePool pool,TenantRuntimeAuthority.Lease authority) {}
    public BoundedTenantConnectionProvider(TenantRuntimeAuthority authority,TenantConnectionAdmission admission,TenantRuntimePool.Factory factory){
        this(authority,admission,factory,Clock.systemUTC());
    }
    public BoundedTenantConnectionProvider(TenantRuntimeAuthority authority,TenantConnectionAdmission admission,TenantRuntimePool.Factory factory,Clock clock){
        this.authority=Objects.requireNonNull(authority);this.admission=Objects.requireNonNull(admission);this.factory=Objects.requireNonNull(factory);this.clock=Objects.requireNonNull(clock);
        if(admission.supportsIdleReclamation())reclaimer.scheduleWithFixedDelay(this::reclaimIdleReservations,100,100,TimeUnit.MILLISECONDS);
    }
    @Override public Connection getConnection(String identifier)throws SQLException{
        TenantContext context=TenantContextHolder.requireCurrent();TenantId tenant=TenantId.parse(identifier);
        if(!context.tenantId().equals(tenant)||closed.get()||!waiting.tryAcquire())throw rejected();
        long deadline=System.nanoTime()+ACQUISITION.toNanos();
        // Capture only local immutable principal data; authorizer I/O is included in the whole deadline.
        TenantRuntimeAuthority.Preparation prepared;
        try{prepared=authority.prepare(context);}
        catch(Exception e){waiting.release();throw rejected();}
        var result=new CompletableFuture<Connection>();
        try{
            workers.execute(()->{
                Connection connection=null;Entry entry=null;TenantRuntimePool pool=null;TenantRuntimeAuthority.Lease verified=null;boolean transferred=false;boolean counted=false;boolean acquiringCounted=false;
                try(AutoCloseable queued=queue(deadline,result)){
                    verified=authorize(prepared,tenant,deadline);entry=entry(verified.credential(),deadline);pool=entry.pool.get(remaining(deadline).toNanos(),TimeUnit.NANOSECONDS);
                    synchronized(pools){while(entry.reclaiming)pools.wait(Math.max(1,remaining(deadline).toMillis()));if(entry.retired||closed.get())throw rejected();entry.borrowers++;entry.acquiring++;counted=true;acquiringCounted=true;}
                    connection=pool.acquire();synchronized(pools){entry.acquiring--;acquiringCounted=false;}validate(verified,tenant);remaining(deadline);
                    synchronized(pools){if(entry.retired||closed.get())throw rejected();}
                    leases.put(connection,new Borrowed(entry,pool,verified));
                    if(!result.complete(connection)){leases.remove(connection);throw rejected();}
                    transferred=true;
                }catch(InterruptedException failure){Thread.currentThread().interrupt();result.completeExceptionally(rejected());}
                catch(Exception failure){result.completeExceptionally(rejected());}
                finally{
                    if(!transferred){if(connection!=null&&pool!=null)pool.invalidate(connection);if(entry!=null)synchronized(pools){if(acquiringCounted)entry.acquiring--;if(counted)entry.borrowers--;reap();}if(verified!=null)try{verified.close();}catch(Exception ignored){}}
                    waiting.release();
                }
            });
        }catch(RejectedExecutionException e){waiting.release();throw rejected();}
        try{return result.get(remaining(deadline).toNanos(),TimeUnit.NANOSECONDS);}
        catch(InterruptedException e){Thread.currentThread().interrupt();abandon(result);throw rejected();}
        catch(Exception e){abandon(result);throw rejected();}
    }
    private TenantConnectionAdmission.Queue queue(long deadline,CompletableFuture<Connection> result)throws SQLException{
        if(closed.get()||result.isDone())throw rejected();
        return admission.enterQueue(remaining(deadline));
    }
    private void abandon(CompletableFuture<Connection> result){
        if(!result.completeExceptionally(rejected())&&!result.isCompletedExceptionally()){
            Connection late=result.getNow(null);if(late!=null)discard(late);
        }
    }
    private void discard(Connection connection){
        Borrowed borrowed=leases.remove(connection);if(borrowed==null)return;
        borrowed.pool.invalidate(connection);
        try{borrowed.authority.close();}catch(Exception ignored){}
        synchronized(pools){borrowed.entry.borrowers--;reap();}
    }
    private TenantRuntimeAuthority.Lease authorize(TenantRuntimeAuthority.Preparation prepared,TenantId tenant,long deadline)throws SQLException{
        TenantRuntimeAuthority.Lease lease=null;
        try{lease=prepared.authorize(remaining(deadline));validate(lease,tenant);remaining(deadline);return lease;}
        catch(Exception failure){if(failure instanceof InterruptedException)Thread.currentThread().interrupt();if(lease!=null)try{lease.close();}catch(Exception ignored){}throw rejected();}
    }
    private Entry entry(EncryptedCredential credential,long deadline)throws Exception{
        Entry entry;boolean create=false;
        synchronized(pools){
            reap();entry=pools.get(credential.binding());
            if(entry!=null&&(!entry.credential.keyVersion().equals(credential.keyVersion())
                    ||!Arrays.equals(entry.credential.nonce(),credential.nonce())
                    ||!Arrays.equals(entry.credential.ciphertext(),credential.ciphertext()))){
                entry.retired=true;if(entry.pool.isDone()&&!entry.pool.isCompletedExceptionally())entry.pool.join().retire();
                reap();entry=pools.get(credential.binding());if(entry!=null)throw rejected();
            }
            if(entry==null){
                List<Entry> same=pools.values().stream().filter(p->p.binding.tenant().equals(credential.binding().tenant())).toList();
                if(same.stream().anyMatch(p->p.binding.generation()>=credential.binding().generation()))throw rejected();
                for(Entry old:same){old.retired=true;if(old.pool.isDone()&&!old.pool.isCompletedExceptionally())old.pool.join().retire();}
                reap();
                if(pools.size()>=MAX_GENERATIONS){
                    for(Entry idle:pools.values())if(!idle.retired&&idle.borrowers==0&&idle.pool.isDone()&&!idle.pool.isCompletedExceptionally()){
                        idle.retired=true;idle.pool.join().retire();break;
                    }
                    reap();
                }
                if(pools.size()>=MAX_GENERATIONS||pools.values().stream().filter(p->p.binding.tenant().equals(credential.binding().tenant())).count()>=2)throw rejected();
                entry=new Entry(credential);pools.put(entry.binding,entry);create=true;
            }
            if(entry.retired)throw rejected();
        }
        if(create){
            try{
                entry.generation=admission.reserveGeneration(entry.binding,remaining(deadline));
                // Publish ownership before retirement: failed closure must remain charged and retryable.
                entry.pool.complete(factory.create(credential,entry.generation));
                if(closed.get()||entry.retired){entry.pool.join().retire();entry.pool.join().close();}
            }catch(Exception failure){entry.retired=true;entry.pool.completeExceptionally(rejected());synchronized(pools){reap();}throw failure;}
        }
        return entry;
    }
    /** Called on trusted generation-state invalidation. Privileged DB revocation is a separate worker authority. */
    void reclaimIdleReservations(){
        Entry selected=null;
        boolean marked=false;
        try{
            if(closed.get())return;
            var request=admission.nextIdleReclaim();if(request.isEmpty())return;
            synchronized(pools){
                selected=pools.get(request.get().binding());
                if(selected==null||selected.retired||selected.reclaiming||selected.acquiring!=0||!selected.pool.isDone()||selected.pool.isCompletedExceptionally())return;
                selected.reclaiming=true;
                marked=true;
            }
            selected.pool.join().reclaimIdle(Math.min(1,request.get().maximum()));
        }catch(Exception unavailable){/* Never free admission merely because an owner did not respond. */}
        finally{if(marked)synchronized(pools){selected.reclaiming=false;pools.notifyAll();}}
    }
    public void retire(TenantId tenant,long generation){synchronized(pools){for(Entry e:pools.values())if(e.binding.tenant().equals(tenant)&&e.binding.generation()==generation){e.retired=true;if(e.pool.isDone()&&!e.pool.isCompletedExceptionally())e.pool.join().retire();}reap();}}
    private void reap(){
        Iterator<Entry> iterator=pools.values().iterator();
        while(iterator.hasNext()){
            Entry e=iterator.next();if(!e.retired||e.borrowers!=0||!e.pool.isDone())continue;
            try{if(!e.pool.isCompletedExceptionally()){TenantRuntimePool pool=e.pool.join();if(!pool.quiescent())continue;pool.close();}if(e.generation==null||e.generation.releaseIfQuiescent())iterator.remove();}
            catch(Exception ignored){/* Retain capacity until closure can be confirmed. */}
        }
    }
    private void validate(TenantRuntimeAuthority.Lease lease,TenantId tenant)throws SQLException{
        if(lease==null||lease.credential()==null||!lease.activeAndCurrent()||!clock.instant().isBefore(lease.credential().binding().expiresAt())||lease.credential().binding().purpose()!=CredentialBinding.Purpose.RUNTIME||!tenant.equals(lease.credential().binding().tenant()))throw rejected();
    }
    private static Duration remaining(long deadline)throws SQLException{long n=deadline-System.nanoTime();if(n<=0)throw rejected();return Duration.ofNanos(n);}
    @Override public void releaseConnection(String identifier,Connection connection)throws SQLException{
        Borrowed borrowed=leases.remove(connection);if(borrowed==null)throw rejected();
        SQLException failure=null;
        try{
            if(!borrowed.entry.binding.tenant().toString().equals(identifier)||!borrowed.authority.current())throw rejected();
            borrowed.pool.release(connection);
        }catch(Exception unavailable){
            failure=rejected();
            try{borrowed.pool.invalidate(connection);}catch(Exception cleanup){failure.addSuppressed(rejected());}
        }
        try{borrowed.authority.close();}catch(Exception cleanup){
            if(failure==null)failure=rejected();else failure.addSuppressed(rejected());
        }finally{synchronized(pools){borrowed.entry.borrowers--;reap();}}
        if(failure!=null)throw failure;
    }
    @Override public Connection getAnyConnection()throws SQLException{throw new SQLException("Tenant metadata requires separately reviewed catalog-only authority");}
    @Override public void releaseAnyConnection(Connection connection)throws SQLException{throw rejected();}
    @Override public boolean supportsAggressiveRelease(){return false;}
    @Override public boolean isUnwrappableAs(Class<?> type){return type!=null&&type.isInstance(this);}
    @Override public <T>T unwrap(Class<T> type){if(isUnwrappableAs(type))return type.cast(this);throw new UnknownUnwrapTypeException(type);}
    @Override public void close(){
        if(closed.compareAndSet(false,true))workers.shutdown();
        reclaimer.shutdownNow();
        try{reclaimer.awaitTermination(2,TimeUnit.SECONDS);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
        List<TenantRuntimePool> closing=new ArrayList<>();
        synchronized(pools){for(Entry entry:pools.values()){entry.retired=true;if(entry.pool.isDone()&&!entry.pool.isCompletedExceptionally())closing.add(entry.pool.join());}}
        for(TenantRuntimePool pool:closing)pool.close();
        List<Map.Entry<Connection,Borrowed>> outstanding;
        synchronized(leases){outstanding=new ArrayList<>(leases.entrySet());}
        for(var item:outstanding){Borrowed borrowed=item.getValue();try{
            if(borrowed.pool.quiescent()&&borrowed.entry.generation.releaseIfQuiescent()){
                synchronized(leases){if(leases.get(item.getKey())!=borrowed)continue;leases.remove(item.getKey());}
                try{borrowed.authority.close();}catch(Exception failure){leases.put(item.getKey(),borrowed);continue;}
                synchronized(pools){borrowed.entry.borrowers--;}
            }
        }catch(Exception ignored){/* No quiescence acknowledgement when closure cannot be confirmed. */}}
        synchronized(pools){reap();}
    }
    /** Local lifecycle signal; privileged server-side revocation requires its separate receipt. */
    public boolean isLocallyDrained(){synchronized(pools){return closed.get()&&workers.isTerminated()&&reclaimer.isTerminated()&&leases.isEmpty()&&pools.isEmpty();}}

    private static SQLException rejected(){return new SQLException("Tenant connection admission rejected");}
}
