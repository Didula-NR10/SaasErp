package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.sql.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import com.saaserp.erp.shared.tenant.application.credential.*;
import static org.junit.jupiter.api.Assertions.*;

/** Required native release gate, executed only after the isolated memory-approved V49 install. */
@org.junit.jupiter.api.Tag("phase07-expansion")
class TenantIdleReclamationPostgresTest {
    static void await(java.util.function.BooleanSupplier condition)throws Exception{
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        while(!condition.getAsBoolean()&&System.nanoTime()<deadline)Thread.sleep(10);
        assertTrue(condition.getAsBoolean());
    }
    @Test void separateJvmObtainsReclaimedIdleCapacityWhileActiveTransactionsRemainPinned()throws Exception{
        try(var f=new TenantCredentialDatabaseFixture()){
            var jobs=new ArrayList<TenantCredentialDatabaseFixture.Job>();for(int i=1;i<=8;i++)jobs.add(f.create(i,CredentialBinding.Purpose.RUNTIME,true));
            var provider=f.provider(f.admission(8,0,1));var held=new ArrayList<Connection>();
            for(int i=0;i<7;i++)for(int n=0;n<8;n++)held.add(TenantCredentialDatabaseFixture.borrow(provider,jobs.get(i).binding().tenant()));
            UUID childId=UUID.fromString("02d00000-"+UUID.randomUUID().toString().substring(9));f.instances.add(childId);
            var output=Files.createTempFile(f.directory,"idle-child-",".log");var cold=jobs.get(7);
            var builder=new ProcessBuilder(System.getProperty("java.home")+"/bin/java","-cp",System.getProperty("surefire.test.class.path",System.getProperty("java.class.path")),TenantIdleReclaimProcessProbe.class.getName(),childId.toString(),cold.binding().tenant().toString(),Long.toString(cold.binding().generation()),f.fixture.getProperty("cluster"),f.fixture.getProperty("serverAddress"),cold.binding().expiresAt().toString());
            builder.environment().keySet().removeIf(k->!Set.of("PATH","HOME","LANG","TEST_DB_HOST","TEST_DB_PORT","TEST_DB_RUNTIME_USER","TEST_DB_RUNTIME_PASSWORD").contains(k));
            var child=builder.redirectErrorStream(true).redirectOutput(output.toFile()).start();
            try(var commands=new java.io.PrintWriter(child.getOutputStream(),true)){
                try(var secret=f.runtimeCipher.open(f.repository.active(cold.binding().tenant()).orElseThrow(),cold.binding())){char[] password=secret.copy();try{commands.println(password);}finally{Arrays.fill(password,'\0');}}
                await(()->{try(var c=f.migration.getConnection();var q=c.createStatement();var r=q.executeQuery("SELECT count(*) FROM platform.tenant_idle_reclaim_request")){r.next();return r.getInt(1)>0;}catch(Exception unavailable){return false;}});
                // Every owner pool is active: the reclaimer must leave all 56 sessions usable.
                for(var c:held)assertTrue(c.isValid(1));
                assertFalse(Files.readString(output).contains("ACQUIRED"));
                provider.releaseConnection(jobs.getFirst().binding().tenant().toString(),held.getFirst());
                await(()->{try{return Files.readString(output).contains("ACQUIRED");}catch(Exception unavailable){return false;}});
                for(int i=1;i<held.size();i++){assertTrue(held.get(i).isValid(1));provider.releaseConnection(jobs.get(i/8).binding().tenant().toString(),held.get(i));}
                commands.println("release");assertTrue(child.waitFor(12,TimeUnit.SECONDS));assertEquals(0,child.exitValue(),"Runtime-only child must complete; private diagnostics retained");
                String report=Files.readString(output);assertTrue(report.contains("LIVE_RELEASE_REJECTED"));assertTrue(report.contains("PASS cross-process idle reclamation and confirmed closure"));
            }finally{if(child.isAlive()){child.destroyForcibly();child.waitFor(3,TimeUnit.SECONDS);}}
        }
    }
}
