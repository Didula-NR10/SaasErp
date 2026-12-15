package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.concurrent.locks.LockSupport;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.tenancy.infrastructure.JdbcTenantResourceQueries;

/** Explicit native acceptance command, outside the bounded CI regression suite. No production fixture or endpoint. */
public final class Phase07Capacity {
    record User(Phase07ProvisioningFixture.Company company,SessionGrant grant) { }
    record Sample(boolean write,long nanos,boolean success) { }
    public static void main(String[] args)throws Exception {
        if(args.length==6&&args[0].equals("discovery")){
            int users=Integer.parseInt(args[1]),companies=Integer.parseInt(args[2]),warmup=Integer.parseInt(args[3]),seconds=Integer.parseInt(args[4]);
            if(!Set.of(5,10,15,20,25,30,40,50,75,100).contains(users)||companies<1||companies>Math.min(users,25)||warmup<2||warmup>120||seconds<20||seconds>600)throw new IllegalArgumentException("Bounded discovery workload required");
            if(!"true".equals(System.getenv("HICH_TEST_BASELINE_POLICY")))throw new IllegalStateException("Installed baseline policy required");
            Path output=Path.of(args[5]);Files.createDirectories(output);
            boolean pass=scenario(companies,warmup,seconds,output,users,true);
            Files.writeString(output.resolve("cleanup.marker"),"fixture_close_completed=true\n",StandardOpenOption.CREATE_NEW);
            if(!pass)throw new IllegalStateException("Discovery SLO or resource safety failed");return;
        }
        if(args.length!=2||!Set.of("smoke","acceptance","diagnostic25","memory").contains(args[0]))throw new IllegalArgumentException("Expected smoke|acceptance|diagnostic25|memory and output directory");
        boolean memory=args[0].equals("memory");boolean smoke=args[0].equals("smoke");Path output=Path.of(args[1]);Files.createDirectories(output);
        Files.writeString(output.resolve("hardware.txt"),"processors="+Runtime.getRuntime().availableProcessors()+"\njava="+System.getProperty("java.version")+"\nos="+System.getProperty("os.name")+" "+System.getProperty("os.arch")+"\n"+Files.readString(Path.of("/proc/meminfo"))+"\ncpu:\n"+Files.readString(Path.of("/proc/cpuinfo"))+"\ncgroup memory.max="+Files.readString(Path.of("/sys/fs/cgroup/memory.max"))+"\ncpu.max="+Files.readString(Path.of("/sys/fs/cgroup/cpu.max")));
        boolean passed=true;
        for(int count:memory?new int[]{1,25}:smoke?new int[]{1}:args[0].equals("diagnostic25")?new int[]{25}:new int[]{1,10,25}){
            passed&=scenario(count,memory||smoke||args[0].equals("diagnostic25")?2:120,memory||smoke||args[0].equals("diagnostic25")?10:600,output);

        }
        if(argsMarker(output))Files.writeString(output.resolve("cleanup.marker"),"fixture_close_completed=true\n",StandardOpenOption.CREATE_NEW);
        if(!passed)throw new IllegalStateException("Capacity SLO failed; inspect recorded actual measurements");
    }
    static boolean scenario(int count,int warmup,int sustained,Path output)throws Exception {
        return scenario(count,warmup,sustained,output,100,false);
    }
    static boolean scenario(int count,int warmup,int sustained,Path output,int userCount,boolean discovery)throws Exception {
        try(var f=new Phase07ProvisioningFixture()) {
            var store=f.store();var companies=new ArrayList<Phase07ProvisioningFixture.Company>();var users=new ArrayList<User>();
            for(int i=0;i<count;i++){var company=f.company();f.activate(company,store);companies.add(company);}
            for(var company:companies)f.workload(company);
            for(int i=0;i<userCount;i++){var company=companies.get(i%count);users.add(new User(company,f.manager(company)));}
            if(argsMarker(output)){
                var database=f.jdbc.queryForMap("SELECT current_setting('max_connections')::int max_connections,current_setting('superuser_reserved_connections')::int super_reserved,current_setting('reserved_connections')::int reserved,pg_size_bytes(current_setting('shared_buffers')) shared_buffers,pg_size_bytes(current_setting('work_mem')) work_mem,pg_size_bytes(current_setting('maintenance_work_mem')) maintenance_work_mem");
                var settings=new StringBuilder();for(var setting:database.entrySet())settings.append(setting.getKey()).append('=').append(setting.getValue()).append('\n');
                Files.writeString(output.resolve("database-memory.properties"),settings);
            }

            try(var runtime=f.runtime();var threads=Executors.newFixedThreadPool(userCount);var redis=new RedisMonitor()) {
                if(argsMarker(output))seedMemoryCohort(runtime,threads,users,Math.min(count,12));
                var samples=new ConcurrentLinkedQueue<Sample>();var writes=new AtomicLong();var warmupErrors=new AtomicLong();var missedTicks=new AtomicLong();var dispatched=new AtomicLong();
                var admissionErrors=new AtomicLong();var poolErrors=new AtomicLong();var databaseErrors=new AtomicLong();var authorityErrors=new AtomicLong();
                var measuredMissedTicks=new AtomicLong();var safetyStop=new AtomicBoolean();var leaks=new AtomicLong();var futures=new ArrayList<Future<?>>();
                long start=System.nanoTime()+TimeUnit.SECONDS.toNanos(1),measure=start+TimeUnit.SECONDS.toNanos(warmup),end=measure+TimeUnit.SECONDS.toNanos(sustained);
                if(argsMarker(output)){
                    Files.writeString(output.resolve("active.marker"),"companies="+count+"\nstart_epoch_ms="+System.currentTimeMillis()+"\n",StandardOpenOption.CREATE_NEW);
                    System.out.println("MEMORY_DIAGNOSTIC_ACTIVE companies="+count+" duration_seconds="+sustained);System.out.flush();
                }
                long deadlocksBefore=f.jdbc.queryForObject("SELECT deadlocks FROM pg_stat_database WHERE datname=current_database()",Long.class);
                for(int index=0;index<userCount;index++) {
                    final int userIndex=index;var user=users.get(index);
                    futures.add(threads.submit(()->{
                        long next=start+TimeUnit.SECONDS.toNanos(1)*userIndex/userCount;int sequence=0;
                        while(next<end&&!safetyStop.get()){long wait=next-System.nanoTime();if(wait>0)LockSupport.parkNanos(wait);if(Thread.interrupted())throw new IllegalStateException("Workload interrupted");
                            long began=System.nanoTime();boolean write=(userIndex+sequence)%5==0,success=false;
                            if(began-next>=TimeUnit.SECONDS.toNanos(1)){
                                missedTicks.incrementAndGet();
                                if(next>=measure){measuredMissedTicks.incrementAndGet();samples.add(new Sample(write,began-next,false));}else warmupErrors.incrementAndGet();
                                sequence++;next+=TimeUnit.SECONDS.toNanos(1);continue;
                            }
                            discoveryFailure.remove();dispatched.incrementAndGet();
                            try {
                                runtime.execute(user.grant,"mobile_shop",write?"erp.inventory.write":"erp.inventory.read",(c,schema)->{
                                    if(write)try(var q=c.prepareStatement("UPDATE "+schema+".business_probe SET quantity=quantity+1,version=version+1 WHERE id=? AND company_marker=? RETURNING company_marker")){
                                        q.setInt(1,1+userIndex%128);q.setObject(2,user.company.id());try(var r=q.executeQuery()){if(!r.next()||!user.company.id().equals(r.getObject(1,UUID.class))||r.next()){leaks.incrementAndGet();throw new IllegalStateException("Write isolation violation");}}
                                    }else try(var q=c.prepareStatement("SELECT company_marker,quantity,version FROM "+schema+".business_probe ORDER BY id LIMIT 8");var r=q.executeQuery()){
                                        int rows=0;while(r.next()){rows++;if(!user.company.id().equals(r.getObject(1,UUID.class))||r.getLong(2)!=r.getLong(3)){leaks.incrementAndGet();throw new IllegalStateException("Read isolation or data violation");}}if(rows!=8)throw new IllegalStateException("Missing fixture rows");
                                    }
                                    return null;
                                });success=true;if(write)writes.incrementAndGet();
                            }catch(RuntimeException rejected){if(next>=measure){String category=discoveryFailure.get();if("admission".equals(category))admissionErrors.incrementAndGet();else if("pool".equals(category))poolErrors.incrementAndGet();else if("database".equals(category))databaseErrors.incrementAndGet();else authorityErrors.incrementAndGet();}/* Every rejection is counted; no retries. */}
                            if(next>=measure)samples.add(new Sample(write,System.nanoTime()-next,success));else if(!success)warmupErrors.incrementAndGet();
                            sequence++;next+=TimeUnit.SECONDS.toNanos(1);
                        }
                    }));
                }
                long[] dbFirst=null,dbLast=null;long dbFrom=0,dbTo=0;
                long peakConnections=0,peakPhysical=0,peakGenerations=0,peakQueue=0,peakCompanyPhysical=0,peakRedisMemory=0,peakCgroupMemory=0,minHostAvailable=Long.MAX_VALUE;boolean limits=true;
                var resources=new StringBuilder("elapsed_seconds,connections,physical,generations,queue,company_physical,redis_memory,cgroup_memory,process_cpu_load,host_available,system_cpu_load,heap_used"+(discovery?",db_commits,db_rollbacks,db_blocks_read,db_blocks_hit,db_rows_updated,db_temp_bytes,redis_cpu_seconds,physical_active,physical_idle,physical_state_hidden":"")+"\n");
                while(System.nanoTime()<end){
                    String resourceSql="SELECT (SELECT count(*) FROM pg_stat_activity WHERE datname=current_database()) connections,(SELECT count(*) FROM platform.tenant_pool_physical) physical,(SELECT count(*) FROM platform.tenant_pool_generation) generations,(SELECT count(*) FROM platform.tenant_pool_queue) queue,(SELECT coalesce(max(n),0) FROM (SELECT count(*) n FROM platform.tenant_pool_physical p JOIN platform.tenant_pool_generation g ON g.token=p.pool GROUP BY g.company) c) company_physical,(SELECT count(*) FROM platform.tenant_pool_physical p WHERE p.backend_pid IS NOT NULL AND EXISTS(SELECT FROM pg_stat_activity a WHERE a.pid=p.backend_pid)) bound_physical";
                    if(discovery)resourceSql+=",(SELECT xact_commit FROM pg_stat_database WHERE datname=current_database()) db_commits,(SELECT xact_rollback FROM pg_stat_database WHERE datname=current_database()) db_rollbacks,(SELECT blks_read FROM pg_stat_database WHERE datname=current_database()) db_blocks_read,(SELECT blks_hit FROM pg_stat_database WHERE datname=current_database()) db_blocks_hit,(SELECT tup_updated FROM pg_stat_database WHERE datname=current_database()) db_rows_updated,(SELECT temp_bytes FROM pg_stat_database WHERE datname=current_database()) db_temp_bytes,(SELECT count(*) FROM platform.tenant_pool_physical p JOIN pg_stat_activity a ON a.pid=p.backend_pid WHERE a.state='active') physical_active,(SELECT count(*) FROM platform.tenant_pool_physical p JOIN pg_stat_activity a ON a.pid=p.backend_pid WHERE a.state='idle') physical_idle,(SELECT count(*) FROM platform.tenant_pool_physical p JOIN pg_stat_activity a ON a.pid=p.backend_pid WHERE a.state IS NULL) physical_state_hidden";
                    var row=f.jdbc.queryForMap(resourceSql);
                    if(discovery){dbLast=new long[]{((Number)row.get("db_commits")).longValue(),((Number)row.get("db_rollbacks")).longValue(),((Number)row.get("db_blocks_read")).longValue(),((Number)row.get("db_blocks_hit")).longValue(),((Number)row.get("db_rows_updated")).longValue(),((Number)row.get("db_temp_bytes")).longValue()};dbTo=System.nanoTime();if(dbFirst==null){dbFirst=dbLast.clone();dbFrom=dbTo;}}

                    long connections=((Number)row.get("connections")).longValue(),physical=((Number)row.get("physical")).longValue(),generations=((Number)row.get("generations")).longValue(),queue=((Number)row.get("queue")).longValue(),perCompany=((Number)row.get("company_physical")).longValue();
                    peakConnections=Math.max(peakConnections,connections);peakPhysical=Math.max(peakPhysical,physical);peakGenerations=Math.max(peakGenerations,generations);peakQueue=Math.max(peakQueue,queue);peakCompanyPhysical=Math.max(peakCompanyPhysical,perCompany);
                    if(argsMarker(output)){
                        Path pending=output.resolve("resources.pending");
                        Files.writeString(pending,"epoch_ms="+System.currentTimeMillis()+"\ncompanies="+count+"\nconnections="+connections+"\nphysical="+physical+"\nbound="+((Number)row.get("bound_physical")).longValue()+"\n");
                        Files.move(pending,output.resolve("active-resources.properties"),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                    }
                    long redisMemory=redis.memory();peakRedisMemory=Math.max(peakRedisMemory,redisMemory);
                    long cgroupMemory=Long.parseLong(Files.readString(Path.of("/sys/fs/cgroup/memory.current")).strip());peakCgroupMemory=Math.max(peakCgroupMemory,cgroupMemory);
                    double processCpu=((com.sun.management.OperatingSystemMXBean)java.lang.management.ManagementFactory.getOperatingSystemMXBean()).getProcessCpuLoad();
                    long hostAvailable=hostAvailableBytes();minHostAvailable=Math.min(minHostAvailable,hostAvailable);
                    if(discovery&&hostAvailable<536870912L){safetyStop.set(true);limits=false;}
                    boolean physicalPolicy=discovery?(physical<=24&&generations<=25&&queue<=64&&perCompany<=2):(physical<=56&&generations<=25&&queue<=64&&perCompany<=8);
                    limits&=physicalPolicy&&redisMemory<=268435456&&redis.evictions()==0&&generations<=25&&queue<=64&&connections<=100;
                    resources.append((System.nanoTime()-start)/1_000_000_000).append(',').append(connections).append(',').append(physical).append(',').append(generations).append(',').append(queue).append(',').append(perCompany).append(',').append(redisMemory).append(',').append(cgroupMemory).append(',').append(processCpu).append(',').append(hostAvailable).append(',').append(((com.sun.management.OperatingSystemMXBean)java.lang.management.ManagementFactory.getOperatingSystemMXBean()).getCpuLoad()).append(',').append(Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory());if(discovery){for(long value:dbLast)resources.append(',').append(value);resources.append(',').append(redis.cpuSeconds()).append(',').append(row.get("physical_active")).append(',').append(row.get("physical_idle")).append(',').append(row.get("physical_state_hidden"));}resources.append('\n');
                    if(safetyStop.get())break;Thread.sleep(1000);
                }
                for(var future:futures)future.get(20,TimeUnit.SECONDS);
                runtime.close(); // Release the bounded runtime sessions before independent login-limited inspection.
                long observedWrites=0;for(var company:companies)observedWrites+=f.reconcileWorkload(company);
                long deadlocks=f.jdbc.queryForObject("SELECT deadlocks FROM pg_stat_database WHERE datname=current_database()",Long.class)-deadlocksBefore;
                long errors=samples.stream().filter(s->!s.success).count();double errorRate=samples.isEmpty()?1:(double)errors/samples.size();
                double read95=percentile(samples.stream().filter(s->!s.write).toList(),.95),write95=percentile(samples.stream().filter(s->s.write).toList(),.95),all99=percentile(new ArrayList<>(samples),.99);
                boolean pass=(!discovery||samples.size()==userCount*sustained)&&read95<=500&&write95<=1000&&all99<=2000&&errorRate<=.005&&limits&&leaks.get()==0&&deadlocks==0&&observedWrites==writes.get();
                String report="status="+(pass?"PASS":"FAIL")+"\ncompanies="+count+"\nusers="+userCount+"\nwarmup_seconds="+warmup+"\nsustained_seconds="+sustained+"\nmix=80% reads (8 inventory rows),20% atomic inventory updates\ncadence=1 operation/user/second; no retries; admission rejections counted\nsamples="+samples.size()+"\nscheduled_throughput="+(double)samples.size()/sustained+"\ndispatched_operations="+dispatched+"\nmissed_scheduled_ticks="+missedTicks+"\nerrors="+errors+"\nerror_rate="+errorRate+"\nwarmup_errors="+warmupErrors+"\nread_p95_ms="+read95+"\nwrite_p95_ms="+write95+"\noverall_p99_ms="+all99+"\nleakage_or_corruption="+leaks+"\ndeadlocks="+deadlocks+"\nsuccessful_writes="+writes+"\nobserved_writes="+observedWrites+"\npeak_connections="+peakConnections+"\npeak_physical="+peakPhysical+"\npeak_generations="+peakGenerations+"\npeak_queue="+peakQueue+"\npeak_company_physical="+peakCompanyPhysical+"\npeak_redis_memory="+peakRedisMemory+"\npeak_cgroup_memory="+peakCgroupMemory+"\n";
                if(discovery)report+="successful_ops_per_second="+(samples.size()-errors)/(double)sustained+"\nadmission_errors="+admissionErrors+"\npool_errors="+poolErrors+"\ndatabase_errors="+databaseErrors+"\nauthority_errors="+authorityErrors+"\ndatabase_or_authority_errors="+(databaseErrors.get()+authorityErrors.get())+"\nmeasured_missed_ticks="+measuredMissedTicks+"\nmin_host_available="+minHostAvailable+"\nresource_safety_stop="+safetyStop+"\n";
                if(discovery&&dbFirst!=null){double observed=(dbTo-dbFrom)/1e9;report+="db_observation_seconds="+observed+"\ndb_transactions_per_second="+((dbLast[0]-dbFirst[0])+(dbLast[1]-dbFirst[1]))/Math.max(.001,observed)+"\ndb_rollback_delta="+(dbLast[1]-dbFirst[1])+"\ndb_blocks_read_delta="+(dbLast[2]-dbFirst[2])+"\ndb_blocks_hit_delta="+(dbLast[3]-dbFirst[3])+"\ndb_rows_updated_delta="+(dbLast[4]-dbFirst[4])+"\ndb_temp_bytes_delta="+(dbLast[5]-dbFirst[5])+"\n";}
                Files.writeString(output.resolve("companies-"+count+".txt"),report);Files.writeString(output.resolve("companies-"+count+"-resources.csv"),resources);Files.deleteIfExists(output.resolve("active.marker"));System.out.println(report);return pass;
            }
        }catch(Exception failure){
            Files.writeString(output.resolve("companies-"+count+".txt"),"status=INCOMPLETE\ncompanies="+count+"\nfailure_class="+failure.getClass().getSimpleName()+"\n");
            throw failure;
        }
    }
    private static final ThreadLocal<String> discoveryFailure=new ThreadLocal<>();
    public static void discoveryCategory(String category){discoveryFailure.set(category);}
    static long hostAvailableBytes()throws Exception{
        return Files.readAllLines(Path.of("/proc/meminfo")).stream().filter(l->l.startsWith("MemAvailable:")).mapToLong(l->Long.parseLong(l.trim().split("\\s+")[1])*1024).findFirst().orElseThrow();
    }
    /** Controlled memory calibration only; the original smoke/matrix cold-start path is unchanged. */
    private static void seedMemoryCohort(JdbcTenantResourceQueries runtime,ExecutorService threads,List<User> users,int companies)throws Exception{
        for(int i=0;i<companies;i++){
            var user=users.get(i);var ready=new CountDownLatch(2);var release=new CountDownLatch(1);var requests=new ArrayList<Future<?>>();
            for(int n=0;n<2;n++)requests.add(threads.submit(()->runtime.execute(user.grant,"mobile_shop","erp.inventory.read",(c,schema)->{
                try(var q=c.createStatement();var r=q.executeQuery("SELECT 1")){if(!r.next()||r.getInt(1)!=1)throw new IllegalStateException();}
                ready.countDown();if(!release.await(1,TimeUnit.SECONDS))throw new IllegalStateException("Memory cohort hold bound exceeded");return null;
            })));
            try{if(!ready.await(1,TimeUnit.SECONDS))throw new IllegalStateException("Controlled memory cohort unavailable");}
            finally{release.countDown();}
            for(var request:requests)request.get(3,TimeUnit.SECONDS);
        }
    }
    private static boolean argsMarker(Path output){return output.getFileName().toString().equals("phase07-memory-gate");}
    static final class RedisMonitor implements AutoCloseable {
        final io.lettuce.core.RedisClient client;final io.lettuce.core.api.StatefulRedisConnection<String,String> connection;final long initialEvictions;
        RedisMonitor(){
            var runtime=Path.of(System.getenv("REDIS_RUNTIME_DIRECTORY"));
            var credentials=com.saaserp.erp.config.ScopedRedisConnections.readPrivate(runtime.resolve("../control/monitor.properties"));
            var uri=io.lettuce.core.RedisURI.Builder.redis(System.getenv("REDIS_HOST"),6380).withSsl(true).withAuthentication(credentials.getProperty("username"),credentials.getProperty("password").toCharArray()).withTimeout(java.time.Duration.ofSeconds(2)).build();
            client=io.lettuce.core.RedisClient.create(uri);client.setOptions(io.lettuce.core.ClientOptions.builder().sslOptions(io.lettuce.core.SslOptions.builder().trustManager(Path.of(System.getenv("REDIS_CA_FILE")).toFile()).build()).build());connection=client.connect();
            if(!connection.sync().aclWhoami().equals("hich_monitor"))throw new IllegalStateException("Scoped monitor identity rejected");
            initialEvictions=value(connection.sync().info("stats"),"evicted_keys");memory();
        }
        long memory(){String info=connection.sync().info("memory");if(value(info,"maxmemory")!=268435456||!info.contains("maxmemory_policy:noeviction\r\n"))throw new IllegalStateException("Redis policy changed");return value(info,"used_memory");}
        double cpuSeconds(){String info=connection.sync().info("cpu");return info.lines().filter(line->line.startsWith("used_cpu_sys:")||line.startsWith("used_cpu_user:")).mapToDouble(line->Double.parseDouble(line.substring(line.indexOf(':')+1).strip())).sum();}
        long evictions(){return value(connection.sync().info("stats"),"evicted_keys")-initialEvictions;}
        static long value(String info,String key){return info.lines().filter(line->line.startsWith(key+":")).mapToLong(line->Long.parseLong(line.substring(key.length()+1).strip())).findFirst().orElseThrow();}
        @Override public void close(){connection.close();client.shutdown();}
    }
    static double percentile(List<Sample> samples,double p){if(samples.isEmpty())return Double.POSITIVE_INFINITY;long[] sorted=samples.stream().mapToLong(Sample::nanos).sorted().toArray();return sorted[(int)Math.ceil(sorted.length*p)-1]/1_000_000.0;}
}
