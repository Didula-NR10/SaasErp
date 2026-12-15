package com.saaserp.erp.shared.tenant.infrastructure.credential;

import static org.junit.jupiter.api.Assertions.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import com.saaserp.erp.shared.tenant.application.*;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.domain.TenantSchemaIdentifier;
import com.saaserp.erp.shared.tenant.infrastructure.pool.*;

/** Executes against the separately attested fixture; missing configuration is a failure, never a skip. */
class TenantCredentialPostgresTest {
    TenantCredentialDatabaseFixture f;
    @BeforeEach void open()throws Exception{f=new TenantCredentialDatabaseFixture();}
    @AfterEach void close()throws Exception{if(f!=null)f.close();}
    static String schema(int tenant){return TenantSchemaIdentifier.from(TenantCredentialDatabaseFixture.tenant(tenant)).value();}
    static String scalar(Connection c,String sql)throws SQLException{try(var q=c.createStatement();var r=q.executeQuery(sql)){assertTrue(r.next());return r.getString(1);}}
    static void denied(Connection c,String sql){SQLException e=assertThrows(SQLException.class,()->scalar(c,sql));assertEquals("42501",e.getSQLState());}
    long[] snapshot()throws SQLException{try(var c=f.harness.getConnection();var q=c.createStatement();var r=q.executeQuery("SELECT * FROM tenant_admission.test_capacity_snapshot()")){assertTrue(r.next());return new long[]{r.getLong(1),r.getLong(2),r.getLong(3),r.getLong(4),r.getLong(5)};}}
    Connection direct(EncryptedCredential envelope,TenantCredentialCipher cipher)throws SQLException{
        try(var secret=cipher.open(envelope,envelope.binding())){char[] password=secret.copy();try{return DriverManager.getConnection(f.url,envelope.binding().login(),new String(password));}finally{Arrays.fill(password,'\0');}}
    }
    @Test void restrictedApplicationRoutingAndQualifiedSqlCannotCrossTenants()throws Exception{
        var a=f.create(1,CredentialBinding.Purpose.RUNTIME,true);f.create(2,CredentialBinding.Purpose.RUNTIME,true);
        var provider=f.provider(f.admission(8,4,1));
        var c=TenantCredentialDatabaseFixture.borrow(provider,a.binding().tenant());
        assertEquals("tenant-01",scalar(c,"SELECT marker FROM business_probe ORDER BY id LIMIT 1"));
        denied(c,"SELECT marker FROM "+schema(2)+".business_probe");
        denied(c,"INSERT INTO "+schema(2)+".business_probe(marker) VALUES('forbidden') RETURNING marker");
        denied(c,"SELECT * FROM platform.tenant_runtime_credentials");
        denied(c,"SELECT * FROM provisioning_security.credential_jobs");
        provider.releaseConnection(a.binding().tenant().toString(),c);
        try(var scope=TenantContextHolder.bind(new TenantContext(a.binding().tenant()))){assertThrows(SQLException.class,()->provider.getConnection(TenantCredentialDatabaseFixture.tenant(2).toString()));}
        f.allowed.remove(TenantCredentialDatabaseFixture.tenant(2));
        assertThrows(SQLException.class,()->TenantCredentialDatabaseFixture.borrow(provider,TenantCredentialDatabaseFixture.tenant(2)));
        assertThrows(SQLException.class,provider::getAnyConnection);
        assertEquals(1,snapshot()[1]);
    }
    @Test void absentCredentialAndRevokedPrincipalCannotUseSharedFallback()throws Exception{
        var provider=f.provider(f.admission(8,4,1));
        assertThrows(SQLException.class,()->TenantCredentialDatabaseFixture.borrow(provider,TenantCredentialDatabaseFixture.tenant(12)));
        f.create(1,CredentialBinding.Purpose.RUNTIME,true);f.principalCurrent.set(false);
        assertThrows(SQLException.class,()->TenantCredentialDatabaseFixture.borrow(provider,TenantCredentialDatabaseFixture.tenant(1)));
        assertEquals(0,snapshot()[2]);
    }
    @Test void durableNonceAllocationIsUniqueAcrossIndependentKeyServicesAndRuntimeCannotUseMigrationCounter()throws Exception{
        var first=f.keys(CredentialBinding.Purpose.RUNTIME);var second=f.keys(CredentialBinding.Purpose.RUNTIME);
        Set<String> nonces=ConcurrentHashMap.newKeySet();
        try(var executor=Executors.newFixedThreadPool(8)){
            List<Future<?>> tasks=new ArrayList<>();for(int i=0;i<64;i++){final int n=i;tasks.add(executor.submit(()->{assertTrue(nonces.add(Base64.getEncoder().encodeToString((n%2==0?first:second).reserveNonce(f.version))));}));}
            for(var task:tasks)task.get(10,TimeUnit.SECONDS);
        }
        assertEquals(64,nonces.size());
        try(var c=f.runtime.getConnection();var q=c.prepareStatement("SELECT platform.reserve_credential_nonce('MIGRATION',?)")){q.setString(1,f.version);SQLException denied=assertThrows(SQLException.class,q::execute);assertEquals("42501",denied.getSQLState());}
        assertThrows(IllegalStateException.class,()->first.reserveNonce("unregistered_key"));
    }
    @Test void purposeAndTenantSubstitutionFailBeforePrivilegedCredentialInstallation()throws Exception{
        var job=f.approve(TenantCredentialDatabaseFixture.tenant(1),CredentialBinding.Purpose.RUNTIME);
        var other=new CredentialBinding(TenantCredentialDatabaseFixture.tenant(2),"hich_erp_test",CredentialBinding.Purpose.RUNTIME,job.binding().generation(),job.binding().expiresAt());
        var issued=new TenantCredentialIssuer(f.runtimeCipher).issue(other);
        assertThrows(IllegalStateException.class,()->f.control.stage(job.id(),issued));
        assertEquals(JdbcTenantCredentialControl.State.APPROVED,f.control.state(job.id()));
        var migration=f.create(1,CredentialBinding.Purpose.MIGRATION,true);
        try(var c=f.runtime.getConnection()){denied(c,"SELECT * FROM provisioning_security.load_migration_credential('"+migration.id()+"')");}
        try(var c=f.issuer.getConnection();var q=c.prepareStatement("SELECT * FROM provisioning_security.load_migration_credential(?)")){
            q.setObject(1,migration.id());try(var r=q.executeQuery()){assertTrue(r.next());var envelope=new EncryptedCredential(migration.binding(),r.getString("key_version"),r.getBytes("nonce"),r.getBytes("ciphertext"));
                assertThrows(IllegalStateException.class,()->f.runtimeCipher.open(envelope,migration.binding()));
                try(var privileged=direct(envelope,f.migrationCipher)){try(var set=privileged.createStatement()){set.execute("SET ROLE hich_t_o_"+migration.binding().tenant().value().toString().replace("-",""));} assertTrue(scalar(privileged,"SELECT current_user").startsWith("hich_t_o_"));denied(privileged,"SELECT marker FROM "+schema(2)+".business_probe");}
            }
        }
    }
    @Test void rotationDisablesOldLoginWhileExistingGenerationDrainsThenRevocationTerminatesSessions()throws Exception{
        var old=f.create(1,CredentialBinding.Purpose.RUNTIME,true);var oldEnvelope=f.repository.active(old.binding().tenant()).orElseThrow();
        var provider=f.provider(f.admission(8,4,1));Connection held=TenantCredentialDatabaseFixture.borrow(provider,old.binding().tenant());
        String oldPid=scalar(held,"SELECT pg_backend_pid()");
        var next=f.create(1,CredentialBinding.Purpose.RUNTIME,true);
        assertEquals(JdbcTenantCredentialControl.State.DRAINING,f.control.state(old.id()));
        assertThrows(SQLException.class,()->direct(oldEnvelope,f.runtimeCipher));
        assertEquals("tenant-01",scalar(held,"SELECT marker FROM business_probe ORDER BY id LIMIT 1"));
        Connection current=TenantCredentialDatabaseFixture.borrow(provider,next.binding().tenant());
        assertNotEquals(oldPid,scalar(current,"SELECT pg_backend_pid()"));
        assertEquals(next.binding().login(),scalar(current,"SELECT current_user"));
        provider.releaseConnection(old.binding().tenant().toString(),held);
        assertEquals(JdbcTenantCredentialControl.State.REVOKED,f.control.revoke(old.id()));
        var nextEnvelope=f.repository.active(next.binding().tenant()).orElseThrow();
        assertEquals(JdbcTenantCredentialControl.State.REVOKED,f.control.revoke(next.id()));
        assertThrows(SQLException.class,()->scalar(current,"SELECT 1"));
        assertThrows(SQLException.class,()->direct(nextEnvelope,f.runtimeCipher));
        assertThrows(SQLException.class,()->provider.releaseConnection(next.binding().tenant().toString(),current));
        assertThrows(SQLException.class,()->TenantCredentialDatabaseFixture.borrow(provider,next.binding().tenant()));
    }
    @Test void disableAndQuiesceRequireDifferentCommittedTransactions()throws Exception{
        var job=f.create(1,CredentialBinding.Purpose.RUNTIME,true);
        try(var c=f.issuer.getConnection()){
            c.setAutoCommit(false);try(var q=c.createStatement()){q.execute("SET LOCAL statement_timeout='5s'");}
            try(var q=c.prepareStatement("SELECT provisioning_security.manage_tenant_credential(?,?)")){
                q.setObject(1,job.id());q.setString(2,"DISABLE");q.execute();q.setString(2,"QUIESCE");
                SQLException failure=assertThrows(SQLException.class,q::execute);assertEquals("55000",failure.getSQLState());
            }finally{c.rollback();c.setAutoCommit(true);}
        }
        assertEquals(JdbcTenantCredentialControl.State.ACTIVE,f.control.state(job.id()));
        assertEquals(JdbcTenantCredentialControl.State.REVOKED,f.control.revoke(job.id()));
    }
    @Test void hundredConcurrentAcquisitionsRemainBoundedAndExhaustionReturnsWithinDeadline()throws Exception{
        var job=f.create(1,CredentialBinding.Purpose.RUNTIME,true);var provider=f.provider(f.admission(8,4,1));
        var held=new ArrayList<Connection>();for(int i=0;i<TenantCredentialDatabaseFixture.companyPhysicalLimit();i++)held.add(TenantCredentialDatabaseFixture.borrow(provider,job.binding().tenant()));
        long start=System.nanoTime();
        try(var executor=Executors.newFixedThreadPool(100)){
            List<Future<Boolean>> tasks=new ArrayList<>();for(int i=0;i<100;i++)tasks.add(executor.submit(()->{try{var unexpected=TenantCredentialDatabaseFixture.borrow(provider,job.binding().tenant());provider.releaseConnection(job.binding().tenant().toString(),unexpected);return false;}catch(SQLException expected){return true;}}));
            for(var task:tasks)assertTrue(task.get(6,TimeUnit.SECONDS));
        }
        assertTrue(Duration.ofNanos(System.nanoTime()-start).compareTo(Duration.ofSeconds(6))<0);
        long[] counts=snapshot();assertEquals(TenantCredentialDatabaseFixture.companyPhysicalLimit(),counts[2]);assertTrue(counts[4]<=TenantCredentialDatabaseFixture.companyPhysicalLimit());assertTrue(counts[3]<=64);assertEquals(1,counts[1]);
        for(var c:held)provider.releaseConnection(job.binding().tenant().toString(),c);
    }
    @Test void twoIndependentCoordinatorsShareCompanyPhysicalAndQueueLimits()throws Exception{
        var job=f.create(1,CredentialBinding.Purpose.RUNTIME,true);var a=f.admission(4,2,1);var b=f.admission(4,2,1);
        var left=f.provider(a);var right=f.provider(b);
        var leftHeld=new ArrayList<Connection>();var rightHeld=new ArrayList<Connection>();for(int i=0;i<TenantCredentialDatabaseFixture.companyPhysicalLimit()/2;i++){leftHeld.add(TenantCredentialDatabaseFixture.borrow(left,job.binding().tenant()));rightHeld.add(TenantCredentialDatabaseFixture.borrow(right,job.binding().tenant()));}
        assertEquals(TenantCredentialDatabaseFixture.companyPhysicalLimit(),snapshot()[2]);assertThrows(SQLException.class,()->TenantCredentialDatabaseFixture.borrow(right,job.binding().tenant()));
        // Caller timeout precedes the admission worker's finally/SQL queue release.
        // Observe that cleanup before the separate 64-slot saturation assertion.
        long queued=snapshot()[3],initialQueued=queued;long cleanupDeadline=System.nanoTime()+Duration.ofSeconds(2).toNanos();
        while(queued!=0&&System.nanoTime()<cleanupDeadline){Thread.sleep(5);queued=snapshot()[3];}
        assertEquals(0,queued,"Timed-out acquisition must relinquish its queued admission before queue-cap verification");
        System.out.println("Cross-process queue phase: initial_pending="+initialQueued+", pending_after_cleanup="+queued);
        List<TenantConnectionAdmission.Queue> queue=new ArrayList<>();try{
            for(int i=0;i<64;i++)queue.add((i%2==0?a:b).enterQueue(Duration.ofSeconds(2)));
            assertEquals(64,snapshot()[3]);assertThrows(SQLException.class,()->a.enterQueue(Duration.ofMillis(100)));
        }finally{for(var token:queue)token.close();}
        for(var c:leftHeld)left.releaseConnection(job.binding().tenant().toString(),c);for(var c:rightHeld)right.releaseConnection(job.binding().tenant().toString(),c);
    }
    @Test void activeCompaniesSaturateInstalledPhysicalSessionsWithoutEviction()throws Exception{
        int companies=TenantCredentialDatabaseFixture.baselinePolicy()?12:7;
        List<TenantCredentialDatabaseFixture.Job> jobs=new ArrayList<>();for(int i=1;i<=companies;i++)jobs.add(f.create(i,CredentialBinding.Purpose.RUNTIME,true));
        var provider=f.provider(f.admission(8,4,1));List<Connection> held=new ArrayList<>();
        for(var job:jobs)for(int i=0;i<TenantCredentialDatabaseFixture.companyPhysicalLimit();i++)held.add(TenantCredentialDatabaseFixture.borrow(provider,job.binding().tenant()));
        long[] counts=snapshot();assertEquals(companies,counts[1]);assertEquals(TenantCredentialDatabaseFixture.globalPhysicalLimit(),counts[2]);assertEquals(TenantCredentialDatabaseFixture.globalPhysicalLimit(),counts[4]);
        assertThrows(SQLException.class,()->TenantCredentialDatabaseFixture.borrow(provider,jobs.getFirst().binding().tenant()));
        for(int i=0;i<held.size();i++)provider.releaseConnection(jobs.get(i/TenantCredentialDatabaseFixture.companyPhysicalLimit()).binding().tenant().toString(),held.get(i));
    }
    @Test void independentJvmCannotBypassGlobalPhysicalOrQueueAdmission()throws Exception{
        var job=f.create(1,CredentialBinding.Purpose.RUNTIME,true);var admission=f.admission(4,2,1);var provider=f.provider(admission);
        var held=new ArrayList<Connection>();for(int i=0;i<TenantCredentialDatabaseFixture.companyPhysicalLimit();i++)held.add(TenantCredentialDatabaseFixture.borrow(provider,job.binding().tenant()));
        var childId=UUID.fromString("02d00000-"+UUID.randomUUID().toString().substring(9));f.instances.add(childId);
        List<TenantConnectionAdmission.Queue> queued=new ArrayList<>();
        var output=java.nio.file.Files.createTempFile(f.directory,"second-jvm-",".log");
        try{
            for(int i=0;i<32;i++)queued.add(admission.enterQueue(Duration.ofSeconds(2)));
            var builder=new ProcessBuilder(System.getProperty("java.home")+"/bin/java","-cp",System.getProperty("surefire.test.class.path",System.getProperty("java.class.path")),TenantAdmissionProcessProbe.class.getName(),childId.toString(),job.binding().tenant().toString(),Long.toString(job.binding().generation()),f.fixture.getProperty("cluster"),f.fixture.getProperty("serverAddress"));
            var environment=builder.environment();environment.keySet().removeIf(k->!Set.of("PATH","HOME","LANG","TEST_DB_HOST","TEST_DB_PORT","TEST_DB_RUNTIME_USER","TEST_DB_RUNTIME_PASSWORD").contains(k));
            var child=builder.redirectErrorStream(true).redirectOutput(output.toFile()).start();
            try{assertTrue(child.waitFor(12,TimeUnit.SECONDS),"Second JVM must finish within bounded verification time");assertEquals(0,child.exitValue(),()->"Second JVM global admission assertions: "+safeChildFailure(output));}
            finally{if(child.isAlive()){child.destroyForcibly();child.waitFor(3,TimeUnit.SECONDS);}}
            assertTrue(java.nio.file.Files.readString(output).contains("PASS cross-process company physical limit and global queue limit"));
        }finally{for(var token:queued)token.close();for(var c:held)provider.releaseConnection(job.binding().tenant().toString(),c);if(java.nio.file.Files.readString(output).contains("PASS cross-process company physical limit and global queue limit"))java.nio.file.Files.deleteIfExists(output);}
    }

    static String safeChildFailure(java.nio.file.Path path){
        try{return java.nio.file.Files.readAllLines(path).stream().filter(line->line.matches("FAIL child check=[a-z0-9-]+ exception=[A-Za-z0-9]+ sqlState=[A-Za-z0-9]+")).findFirst().orElse("check identifier unavailable; private diagnostics retained");}
        catch(java.io.IOException unavailable){return "private diagnostics unavailable";}
    }

    @Test void competingRotationsLeaveExactlyOneActiveAndOneDrainingGeneration()throws Exception{
        var old=f.create(1,CredentialBinding.Purpose.RUNTIME,true);
        var first=f.create(1,CredentialBinding.Purpose.RUNTIME,false);var second=f.create(1,CredentialBinding.Purpose.RUNTIME,false);
        try(var other=f.source(f.fixture.getProperty("issuerUser"),f.fixture.getProperty("issuerPassword"),"hich-credential-test-racing-issuer");var executor=Executors.newFixedThreadPool(2)){
            var right=new JdbcTenantCredentialControl(other,f::verify);var gate=new CountDownLatch(1);
            var a=executor.submit(()->{gate.await();try{return f.control.activate(first.id())==JdbcTenantCredentialControl.State.ACTIVE;}catch(IllegalStateException expected){return false;}});
            var b=executor.submit(()->{gate.await();try{return right.activate(second.id())==JdbcTenantCredentialControl.State.ACTIVE;}catch(IllegalStateException expected){return false;}});
            gate.countDown();assertNotEquals(a.get(18,TimeUnit.SECONDS),b.get(18,TimeUnit.SECONDS));
        }
        assertEquals(JdbcTenantCredentialControl.State.DRAINING,f.control.state(old.id()));
        var active=f.repository.active(old.binding().tenant()).orElseThrow();
        assertTrue(active.binding().generation()==first.binding().generation()||active.binding().generation()==second.binding().generation());
        assertEquals(JdbcTenantCredentialControl.State.STAGED,f.control.state(active.binding().generation()==first.binding().generation()?second.id():first.id()));
    }

    @Test void hundredUsersAcrossTenAndTwelveCompaniesStayWithinSharedCeilingsAndPreserveCentralAccess()throws Exception{
        for(int companies:new int[]{10,12}){
            for(int i=1;i<=companies;i++)f.create(i,CredentialBinding.Purpose.RUNTIME,true);
            var provider=f.provider(f.admission(8,4,1));var start=new CountDownLatch(1);var completed=new java.util.concurrent.atomic.AtomicInteger();var rejected=new java.util.concurrent.atomic.AtomicInteger();
            try(var executor=Executors.newFixedThreadPool(100);var central=f.source(TenantCredentialDatabaseFixture.required("TEST_DB_RUNTIME_USER"),TenantCredentialDatabaseFixture.required("TEST_DB_RUNTIME_PASSWORD"),"hich-credential-test-central-availability")){
                List<Future<?>> tasks=new ArrayList<>();
                for(int i=0;i<100;i++){final int company=i%companies+1;tasks.add(executor.submit(()->{
                    start.await();var tenant=TenantCredentialDatabaseFixture.tenant(company);
                    Connection c;
                    try{c=TenantCredentialDatabaseFixture.borrow(provider,tenant);}catch(SQLException capacity){rejected.incrementAndGet();return null;}
                    try{assertEquals("tenant-"+String.format(Locale.ROOT,"%02d",company),scalar(c,"SELECT marker FROM business_probe ORDER BY id LIMIT 1"));completed.incrementAndGet();}
                    finally{provider.releaseConnection(tenant.toString(),c);}return null;
                }));}
                start.countDown();try(var c=central.getConnection()){assertEquals("1",scalar(c,"SELECT 1"));}
                for(var task:tasks)task.get(8,TimeUnit.SECONDS);
            }
            assertEquals(100,completed.get()+rejected.get());assertTrue(completed.get()>0);
            long[] counts=snapshot();assertTrue(counts[1]<=12);assertTrue(counts[2]<=TenantCredentialDatabaseFixture.globalPhysicalLimit());assertTrue(counts[3]<=64);assertTrue(counts[4]<=TenantCredentialDatabaseFixture.globalPhysicalLimit());
            System.out.printf("Tenant workload companies=%d users=100 completed=%d boundedRejections=%d physical=%d generations=%d%n",companies,completed.get(),rejected.get(),counts[2],counts[1]);
            f.cleanup();
        }
    }

}
