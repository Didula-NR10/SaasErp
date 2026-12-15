package com.saaserp.erp.shared.tenant.infrastructure.credential;

import org.junit.jupiter.api.Test;
import com.saaserp.erp.platform.tenancy.application.TenantProvisioningWorker;
import static org.junit.jupiter.api.Assertions.*;

class Phase07ProvisioningPostgresTest {
    @Test void actualWorkerMigratesActivatesAndAcknowledgesExactlyOnce() throws Exception {
        try(var fixture=new Phase07ProvisioningFixture()) {
            var company=fixture.company();
            var store=fixture.store();
            var claim=fixture.claimOwned(store,company);assertEquals(company.paid().event(),claim.event());
            assertTrue(store.fencePrevious(claim));
            var attempt=store.prepare(claim);
            fixture.ingress(company);
            assertEquals(com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Progress.RESUMABLE,store.reconcile(attempt));
            store.migrate(attempt,java.time.Duration.ofSeconds(20),java.time.Duration.ofSeconds(15));
            String migrationMetadata=fixture.migrationMetadata(attempt);
            assertTrue(store.fenceMigration(attempt));
            assertEquals(com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Progress.MIGRATED,store.reconcile(attempt),migrationMetadata);
            assertEquals(com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Finalization.COMPLETED,store.finalizeAtomically(attempt));
            assertEquals("ACKNOWLEDGED",fixture.jdbc.queryForObject("SELECT state FROM billing.provisioning_outbox WHERE id=?",String.class,claim.event()));
            assertEquals(2592000L,fixture.jdbc.queryForObject("SELECT extract(epoch FROM valid_until-valid_from)::bigint FROM billing.subscription_periods WHERE subscription_id=?",Long.class,company.paid().subscription()));
            assertEquals(store.receipt(claim),java.util.Optional.of(store.finalizeAtomically(attempt)));
            assertEquals(0,fixture.jdbc.queryForObject("SELECT count(*) FROM billing.pending_provisioning_events(25) WHERE event_id=?",Integer.class,claim.event()));
        }
    }

    @Test void finalizationFailureRollsBackCredentialsResourcesHostPeriodAndAcknowledgement() throws Exception {
        try(var f=new Phase07ProvisioningFixture()) {
            var company=f.company();var store=f.store();var attempt=f.migrated(company,store);
            f.jdbc.execute("CREATE FUNCTION platform.phase07_test_activation_failure() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'Isolated activation rollback';END;$$");
            f.jdbc.execute("CREATE TRIGGER phase07_test_activation_failure BEFORE INSERT ON billing.tenant_activation_receipts FOR EACH ROW WHEN (NEW.company_id='"+company.id()+"'::uuid) EXECUTE FUNCTION platform.phase07_test_activation_failure()");
            try {
                assertThrows(IllegalStateException.class,()->store.finalizeAtomically(attempt));
                assertEquals("PROCESSING",f.jdbc.queryForObject("SELECT state FROM billing.provisioning_outbox WHERE id=?",String.class,attempt.claim().event()));
                assertEquals("PENDING_READINESS",f.jdbc.queryForObject("SELECT state FROM billing.subscription_periods WHERE subscription_id=?",String.class,company.paid().subscription()));
                assertEquals("RESERVED",f.jdbc.queryForObject("SELECT state FROM platform.tenant_host_reservations WHERE company_id=?",String.class,company.id()));
                assertEquals(0,f.jdbc.queryForObject("SELECT count(*) FROM platform.tenant_runtime_credentials WHERE company=? AND state='ACTIVE'",Integer.class,company.id()));
                assertTrue(store.receipt(attempt.claim()).isEmpty());
            }finally{f.jdbc.execute("DROP TRIGGER phase07_test_activation_failure ON billing.tenant_activation_receipts");f.jdbc.execute("DROP FUNCTION platform.phase07_test_activation_failure()");}
            assertEquals(com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Finalization.COMPLETED,store.finalizeAtomically(attempt));
        }
    }
    @Test void currentTenantTransactionsRejectForgeryCrossTenantSqlAndRevokedMembership() throws Exception {
        try(var f=new Phase07ProvisioningFixture()) {
            var a=f.company();var b=f.company();var store=f.store();f.activate(a,store);f.activate(b,store);
            var principal=f.manager(a);f.workload(a);f.workload(b);
            try(var runtime=f.runtime()) {
                assertTrue(runtime.readiness(principal,"mobile_shop").ready());
                assertThrows(org.springframework.security.access.AccessDeniedException.class,()->runtime.execute(principal,"mobile_shop","erp.inventory.read",(c,schema)->{try(var q=c.createStatement()){q.executeQuery("SELECT * FROM tenant_"+b.id().toString().replace("-","")+".business_probe");}return null;}));
                assertThrows(org.springframework.security.access.AccessDeniedException.class,()->runtime.execute(principal,"mobile_shop","erp.inventory.write",(c,schema)->{try(var q=c.createStatement()){q.executeUpdate("UPDATE "+schema+".business_probe SET quantity=quantity+1,version=version+1 WHERE id=1");}throw new IllegalStateException("Rollback required");}));
                assertEquals(Long.valueOf(0),runtime.execute(principal,"mobile_shop","erp.inventory.read",(c,schema)->{try(var q=c.createStatement();var r=q.executeQuery("SELECT sum(version) FROM "+schema+".business_probe")){r.next();return r.getLong(1);}}));
                var forged=new com.saaserp.erp.platform.identity.domain.SessionGrant(principal.id(),principal.accountId(),b.id(),b.hostname(),principal.accountVersion(),principal.membershipVersion(),principal.companyVersion(),principal.issuedAt(),principal.privileged(),principal.assurance());
                assertThrows(org.springframework.security.access.AccessDeniedException.class,()->runtime.readiness(forged,"mobile_shop"));
                assertThrows(org.springframework.security.access.AccessDeniedException.class,()->runtime.execute(principal,"mobile_shop","company.billing.read",(c,schema)->null));
                f.jdbc.update("UPDATE platform.company_memberships SET membership_status='SUSPENDED' WHERE account_id=? AND company_id=?",principal.accountId(),a.id());
                assertThrows(org.springframework.security.access.AccessDeniedException.class,()->runtime.readiness(principal,"mobile_shop"));
                assertEquals(0,f.jdbc.queryForObject("SELECT count(*) FROM platform.tenant_operation_contexts WHERE company_id=?",Integer.class,a.id()));
            }
        }
    }
    @Test void dynamicPublicationRequiresExactTlsHostAndOriginAndRejectsReassignment() throws Exception {
        try(var f=new Phase07ProvisioningFixture()) {
            var a=f.company();var store=f.store();f.activate(a,store);
            var hosts=new com.saaserp.erp.platform.tenancy.infrastructure.JdbcPublishedTenantHosts(new org.springframework.jdbc.core.JdbcTemplate(f.f.runtime));
            var policy=new com.saaserp.erp.platform.identity.infrastructure.HostPolicy("https://portal.example.test",hosts);
            var request=new org.springframework.mock.web.MockHttpServletRequest("POST","/api/v1/erp/mobile_shop/readiness");request.setSecure(true);request.addHeader("Host",a.hostname());request.addHeader("Origin","https://"+a.hostname());
            assertEquals(a.hostname(),policy.requireHost(request));
            request.removeHeader("Origin");request.addHeader("Origin","https://sibling.example.test");assertThrows(IllegalArgumentException.class,()->policy.requireHost(request));
            request.removeHeader("Origin");request.addHeader("Origin","https://"+a.hostname());request.setSecure(false);request.addHeader("X-Forwarded-Proto","https");assertThrows(IllegalArgumentException.class,()->policy.requireHost(request));
            request.setSecure(true);request.addHeader("Host",a.hostname());assertThrows(IllegalArgumentException.class,()->policy.requireHost(request));request.removeHeader("Host");request.addHeader("Host",a.hostname());
            f.jdbc.update("UPDATE platform.auth_companies SET hostname=? WHERE id=?","changed-"+a.hostname(),a.id());
            assertFalse(hosts.approved(a.hostname()));assertThrows(IllegalArgumentException.class,()->policy.requireHost(request));
        }
    }

    @Test void suspendedPurchaserMovesToReviewWithoutStartingPaidTimeOrErpAccess() throws Exception {
        try(var f=new Phase07ProvisioningFixture()) {
            var company=f.company();var store=f.store();var attempt=f.migrated(company,store);
            f.jdbc.update("UPDATE platform.company_memberships SET membership_status='SUSPENDED' WHERE account_id=? AND company_id=?",company.purchaser(),company.id());
            assertEquals(com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Finalization.REVIEW,store.finalizeAtomically(attempt));
            assertEquals("REVIEW",f.jdbc.queryForObject("SELECT state FROM billing.subscription_periods WHERE subscription_id=?",String.class,company.paid().subscription()));
            assertNull(f.jdbc.queryForObject("SELECT valid_from FROM billing.subscription_periods WHERE subscription_id=?",java.sql.Timestamp.class,company.paid().subscription()));
            assertEquals("VERIFIED_PORTAL",f.jdbc.queryForObject("SELECT state FROM platform.tenant_host_reservations WHERE company_id=?",String.class,company.id()));
            assertEquals(0,f.jdbc.queryForObject("SELECT count(*) FROM platform.tenant_runtime_credentials WHERE company=? AND state='ACTIVE'",Integer.class,company.id()));
            assertEquals("ACKNOWLEDGED",f.jdbc.queryForObject("SELECT state FROM billing.provisioning_outbox WHERE id=?",String.class,attempt.claim().event()));
        }
    }
    @Test void expiryRollsBackInFlightTenantWritePreservesDataAndOwnerBillingAccess() throws Exception {
        try(var f=new Phase07ProvisioningFixture()) {
            var company=f.company();var store=f.store();f.activate(company,store);f.workload(company);
            var principal=f.factorUser(company,"OWNER");
            var envelope=f.f.repository.active(new com.saaserp.erp.shared.tenant.domain.TenantId(company.id())).orElseThrow();
            try(var runtime=f.runtime()) {
                assertTrue(runtime.readiness(principal,"mobile_shop").ready());
                f.jdbc.execute("ALTER TABLE billing.subscription_periods DISABLE TRIGGER billing_paid_period_immutable");
                try{f.jdbc.update("UPDATE billing.subscription_periods SET valid_from=t.now-interval '720 hours'+interval '2 seconds',valid_until=t.now+interval '2 seconds' FROM (SELECT clock_timestamp() now) t WHERE subscription_id=?",company.paid().subscription());}
                finally{f.jdbc.execute("ALTER TABLE billing.subscription_periods ENABLE TRIGGER billing_paid_period_immutable");}
                assertThrows(org.springframework.security.access.AccessDeniedException.class,()->runtime.execute(principal,"mobile_shop","erp.inventory.write",(c,schema)->{
                    try(var q=c.createStatement()){q.executeUpdate("UPDATE "+schema+".business_probe SET quantity=quantity+1,version=version+1 WHERE id=1");}
                    Thread.sleep(2500);return null;
                }));
                assertThrows(org.springframework.security.access.AccessDeniedException.class,()->runtime.readiness(principal,"mobile_shop"));
                var billing=new com.saaserp.erp.platform.authorization.infrastructure.JdbcAuthorizationRepository(new org.springframework.jdbc.core.JdbcTemplate(f.f.runtime));
                assertTrue(billing.permitsCompany(principal,company.id(),"company.billing.read"));
                try(var secret=f.f.runtimeCipher.open(envelope,envelope.binding())) {
                    char[] password=secret.copy();
                    try(var c=java.sql.DriverManager.getConnection(f.f.url,envelope.binding().login(),new String(password));var q=c.createStatement()) {
                        f.f.verify(c);try(var r=q.executeQuery("SELECT count(*),sum(version) FROM tenant_"+company.id().toString().replace("-","")+".business_probe")){assertTrue(r.next());assertEquals(128,r.getInt(1));assertEquals(0,r.getLong(2));}
                    }finally{java.util.Arrays.fill(password,'\0');}
                }
            }
        }
    }

    @Test void verifiedRenewalRotatesCredentialsWithoutAnotherEventOrReallocatingTime() throws Exception {
        try(var f=new Phase07ProvisioningFixture()) {
            var company=f.company();var store=f.store();f.activate(company,store);
            long first=f.jdbc.queryForObject("SELECT generation FROM platform.tenant_runtime_credentials WHERE company=? AND state='ACTIVE'",Long.class,company.id());
            var initial=f.jdbc.queryForMap("SELECT valid_from,valid_until FROM billing.subscription_periods WHERE subscription_id=?",company.paid().subscription());
            try(var renewal=new com.saaserp.erp.platform.billing.infrastructure.ScopedPaidCompanyFixture(f.jdbc,company.purchaser(),company.id(),false,"mobile_shop",false,false)) {
                assertEquals(company.paid().event(),renewal.event());assertEquals(company.paid().subscription(),renewal.subscription());
                assertEquals(2,f.jdbc.queryForObject("SELECT count(*) FROM billing.subscription_periods WHERE subscription_id=? AND state='ALLOCATED' AND valid_until-valid_from=interval '720 hours'",Integer.class,renewal.subscription()));
                store.maintenance();
                long second=f.jdbc.queryForObject("SELECT generation FROM platform.tenant_runtime_credentials WHERE company=? AND state='ACTIVE'",Long.class,company.id());assertTrue(second>first);
                store.maintenance();assertEquals(second,f.jdbc.queryForObject("SELECT generation FROM platform.tenant_runtime_credentials WHERE company=? AND state='ACTIVE'",Long.class,company.id()));
                assertEquals(1,f.jdbc.queryForObject("SELECT count(*) FROM billing.provisioning_outbox WHERE subscription_id=?",Integer.class,renewal.subscription()));
                assertEquals("ACKNOWLEDGED",f.jdbc.queryForObject("SELECT state FROM billing.provisioning_outbox WHERE id=?",String.class,renewal.event()));
                assertEquals(initial,f.jdbc.queryForMap("SELECT valid_from,valid_until FROM billing.subscription_periods WHERE subscription_id=? ORDER BY sequence LIMIT 1",renewal.subscription()));
            }
        }
    }

    @Test void membershipRevocationSerializesWithTheActualTenantCommit() throws Exception {
        try(var f=new Phase07ProvisioningFixture()) {
            var company=f.company();var store=f.store();f.activate(company,store);var principal=f.manager(company);f.workload(company);
            var entered=new java.util.concurrent.CountDownLatch(1);var release=new java.util.concurrent.CountDownLatch(1);
            try(var runtime=f.runtime();var threads=java.util.concurrent.Executors.newSingleThreadExecutor()) {
                var operation=threads.submit(()->runtime.execute(principal,"mobile_shop","erp.inventory.write",(c,schema)->{
                    try(var q=c.createStatement()){q.executeUpdate("UPDATE "+schema+".business_probe SET quantity=quantity+1,version=version+1 WHERE id=1");}
                    entered.countDown();if(!release.await(5,java.util.concurrent.TimeUnit.SECONDS))throw new IllegalStateException("Race synchronization expired");return true;
                }));
                try {
                    assertTrue(entered.await(5,java.util.concurrent.TimeUnit.SECONDS));
                    var tx=new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(f.f.migration));
                    assertThrows(org.springframework.dao.DataAccessException.class,()->tx.executeWithoutResult(status->{f.jdbc.execute("SET LOCAL lock_timeout='200ms'");f.jdbc.update("UPDATE platform.company_memberships SET membership_status='SUSPENDED' WHERE account_id=? AND company_id=?",principal.accountId(),company.id());}));
                }finally{release.countDown();}
                assertTrue(operation.get(5,java.util.concurrent.TimeUnit.SECONDS));
                f.jdbc.update("UPDATE platform.company_memberships SET membership_status='SUSPENDED' WHERE account_id=? AND company_id=?",principal.accountId(),company.id());
                assertThrows(org.springframework.security.access.AccessDeniedException.class,()->runtime.readiness(principal,"mobile_shop"));
            }
        }
    }
    @Test void deliberateNoisyTenantOverloadPreservesAnotherTenantAndCentralBilling() throws Exception {
        try(var f=new Phase07ProvisioningFixture()) {
            var a=f.company();var b=f.company();var store=f.store();f.activate(a,store);f.activate(b,store);
            var noisy=f.manager(a);var quiet=f.factorUser(b,"OWNER");
            try(var runtime=f.runtime();var threads=java.util.concurrent.Executors.newFixedThreadPool(17)) {
                var begin=new java.util.concurrent.CountDownLatch(1);var denied=new java.util.concurrent.atomic.AtomicInteger();var jobs=new java.util.ArrayList<java.util.concurrent.Future<?>>();
                for(int i=0;i<16;i++)jobs.add(threads.submit(()->{try{begin.await();runtime.execute(noisy,"mobile_shop","erp.inventory.read",(c,schema)->{try(var q=c.createStatement()){q.execute("SELECT pg_sleep(0.4)");}return null;});}catch(org.springframework.security.access.AccessDeniedException rejected){denied.incrementAndGet();}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new IllegalStateException(interrupted);}}));
                begin.countDown();assertTrue(runtime.readiness(quiet,"mobile_shop").ready());
                var billing=new com.saaserp.erp.platform.authorization.infrastructure.JdbcAuthorizationRepository(new org.springframework.jdbc.core.JdbcTemplate(f.f.runtime));assertTrue(billing.permitsCompany(quiet,b.id(),"company.billing.read"));
                for(var job:jobs)job.get(10,java.util.concurrent.TimeUnit.SECONDS);assertTrue(denied.get()>0);
                assertTrue(runtime.readiness(quiet,"mobile_shop").ready());
            }
        }
    }

    @Test void concurrentDurableWorkersProvisionDistinctCompaniesAndDuplicatePollingIsIdle() throws Exception {
        try(var f=new Phase07ProvisioningFixture()) {
            var a=f.company();var b=f.company("salon");var ingressGate=new java.util.concurrent.CountDownLatch(1);var first=f.store(ingressGate);var second=f.store(ingressGate);
            try(var threads=java.util.concurrent.Executors.newFixedThreadPool(3)) {
                var ingress=threads.submit(()->{
                    try{
                        var pending=new java.util.ArrayList<>(java.util.List.of(a,b));long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
                        while(!pending.isEmpty()){
                            var iterator=pending.iterator();
                            while(iterator.hasNext()){
                                var company=iterator.next();
                                if(f.jdbc.queryForObject("SELECT count(*) FROM platform.tenant_registry WHERE company_id=?",Integer.class,company.id())>0){f.ingress(company);iterator.remove();}
                            }
                            if(!pending.isEmpty()){if(System.nanoTime()>deadline)throw new IllegalStateException("Ingress registry wait expired");Thread.sleep(5);}
                        }
                    }catch(Exception failure){throw new IllegalStateException("Independent isolated ingress attestation failed",failure);}
                    finally{ingressGate.countDown();}
                });
                var one=threads.submit(()->new TenantProvisioningWorker(first).runOnce());var two=threads.submit(()->new TenantProvisioningWorker(second).runOnce());
                ingress.get(12,java.util.concurrent.TimeUnit.SECONDS);
                assertEquals(TenantProvisioningWorker.Result.COMPLETED,one.get(30,java.util.concurrent.TimeUnit.SECONDS));assertEquals(TenantProvisioningWorker.Result.COMPLETED,two.get(30,java.util.concurrent.TimeUnit.SECONDS));
                assertEquals(TenantProvisioningWorker.Result.IDLE,new TenantProvisioningWorker(first).runOnce());
                for(var company:java.util.List.of(a,b)) {
                    assertEquals(1,f.jdbc.queryForObject("SELECT count(*) FROM pg_namespace WHERE nspname=?",Integer.class,"tenant_"+company.id().toString().replace("-","")));
                    assertEquals(1,f.jdbc.queryForObject("SELECT count(*) FROM billing.tenant_activation_receipts WHERE company_id=?",Integer.class,company.id()));
                    assertEquals(1,f.jdbc.queryForObject("SELECT count(*) FROM billing.subscription_periods WHERE subscription_id=? AND valid_until-valid_from=interval '720 hours'",Integer.class,company.paid().subscription()));
                }
            }
        }
    }

    @Test void dedicatedWorkerUidCompletesNativeDeliveryWithOnlyItsScopedPrivateInputs() throws Exception {
        java.nio.file.Path root=java.nio.file.Files.createTempDirectory("phase07-worker-boundary-");Process process=null;
        try(var f=new Phase07ProvisioningFixture()) {
            var company=f.company();var publicClasses=root.resolve("classes");var privateInput=root.resolve("input");
            var ingressGate=root.resolve("ingress.gate");java.nio.file.Files.writeString(ingressGate,"WAIT");
            java.nio.file.Files.setPosixFilePermissions(ingressGate,java.nio.file.attribute.PosixFilePermissions.fromString("rw-r--r--"));
            java.nio.file.Files.setPosixFilePermissions(root,java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"));
            java.nio.file.Files.createDirectory(privateInput);java.nio.file.Files.setPosixFilePermissions(privateInput,java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
            try(var paths=java.nio.file.Files.walk(java.nio.file.Path.of("target/classes"))) {
                for(var source:paths.toList()){var target=publicClasses.resolve(java.nio.file.Path.of("target/classes").relativize(source));if(java.nio.file.Files.isDirectory(source)){java.nio.file.Files.createDirectories(target);java.nio.file.Files.setPosixFilePermissions(target,java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"));}else{java.nio.file.Files.copy(source,target);java.nio.file.Files.setPosixFilePermissions(target,java.nio.file.attribute.PosixFilePermissions.fromString("rw-r--r--"));}}
            }
            String processClass=Phase07WorkerProcess.class.getName().replace('.','/')+".class";var target=publicClasses.resolve(processClass);java.nio.file.Files.createDirectories(target.getParent());
            try(var in=Phase07WorkerProcess.class.getClassLoader().getResourceAsStream(processClass)){java.nio.file.Files.copy(in,target);}java.nio.file.Files.setPosixFilePermissions(target,java.nio.file.attribute.PosixFilePermissions.fromString("rw-r--r--"));
            for(var purpose:com.saaserp.erp.shared.tenant.application.credential.CredentialBinding.Purpose.values()) {
                var material=f.material(purpose);String version=material.activeVersion();byte[] key=material.resolve(version).getEncoded();
                try{java.nio.file.Files.writeString(privateInput.resolve(purpose.name()+".properties"),"database=hich_erp_test\npurpose="+purpose+"\nactive="+version+"\nkey."+version+"="+java.util.Base64.getEncoder().encodeToString(key)+"\n");}finally{java.util.Arrays.fill(key,(byte)0);}
            }
            var config=privateInput.resolve("worker.properties");java.nio.file.Files.writeString(config,"url="+f.f.url+"\ncluster="+f.f.fixture.getProperty("cluster")+"\naddress="+f.f.fixture.getProperty("serverAddress")+"\nconsumerPassword="+f.consumer.getProperty("password")+"\nissuerPassword="+f.f.fixture.getProperty("issuerPassword")+"\nruntimeKeys="+privateInput.resolve("RUNTIME.properties")+"\nmigrationKeys="+privateInput.resolve("MIGRATION.properties")+"\ningressGate="+ingressGate+"\n");
            try(var files=java.nio.file.Files.list(privateInput)){for(var file:files.toList())java.nio.file.Files.setPosixFilePermissions(file,java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));}
            assertEquals(0,new ProcessBuilder("sudo","-n","chown","-R","10003:10003",privateInput.toString()).start().waitFor());
            assertEquals(1,new ProcessBuilder("sudo","-n","setpriv","--reuid=65534","--regid=65534","--clear-groups","test","-r",config.toString()).start().waitFor());
            var dependencyDirectory=root.resolve("dependencies");java.nio.file.Files.createDirectory(dependencyDirectory);
            java.nio.file.Files.setPosixFilePermissions(dependencyDirectory,java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"));
            var dependencies=new java.util.ArrayList<String>();int dependencyIndex=0;
            for(String dependency:java.util.Arrays.stream(System.getProperty("surefire.test.class.path",System.getProperty("java.class.path")).split(java.io.File.pathSeparator)).filter(path->path.endsWith(".jar")).toList()) {
                var copy=dependencyDirectory.resolve(String.format("%03d-%s",dependencyIndex++,java.nio.file.Path.of(dependency).getFileName()));
                java.nio.file.Files.copy(java.nio.file.Path.of(dependency),copy);java.nio.file.Files.setPosixFilePermissions(copy,java.nio.file.attribute.PosixFilePermissions.fromString("rw-r--r--"));dependencies.add(copy.toString());
            }
            var output=root.resolve("worker.log");
            process=new ProcessBuilder("sudo","-n","setpriv","--reuid=10003","--regid=10003","--clear-groups","--no-new-privs","/usr/bin/env","-i","PATH="+System.getenv("PATH"),System.getProperty("java.home")+"/bin/java","-cp",publicClasses+java.io.File.pathSeparator+String.join(java.io.File.pathSeparator,dependencies),Phase07WorkerProcess.class.getName(),config.toString()).redirectErrorStream(true).redirectOutput(output.toFile()).start();
            long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
            while(f.jdbc.queryForObject("SELECT count(*) FROM platform.tenant_registry WHERE company_id=?",Integer.class,company.id())==0){if(!process.isAlive())throw new IllegalStateException("Native worker exited before registry reservation: "+java.nio.file.Files.readString(output));if(System.nanoTime()>deadline)throw new IllegalStateException("Native process registry wait expired");Thread.sleep(20);}
            f.ingress(company);java.nio.file.Files.writeString(ingressGate,"GO");assertTrue(process.waitFor(25,java.util.concurrent.TimeUnit.SECONDS));
            String log=java.nio.file.Files.readString(output);assertEquals(0,process.exitValue(),log);assertTrue(log.contains("RESULT COMPLETED"),log);
            for(String secret:java.util.List.of(f.consumer.getProperty("password"),f.f.fixture.getProperty("issuerPassword")))assertFalse(log.contains(secret));
            assertEquals("ACKNOWLEDGED",f.jdbc.queryForObject("SELECT state FROM billing.provisioning_outbox WHERE id=?",String.class,company.paid().event()));
        }finally{
            if(process!=null&&process.isAlive()){process.destroyForcibly();process.waitFor(5,java.util.concurrent.TimeUnit.SECONDS);}
            assertEquals(0,new ProcessBuilder("sudo","-n","rm","-rf","--",root.toString()).start().waitFor());
        }
    }

    @Test void serverDeadlineStopsPausedExecutorAndRecoveryFencesItBeforeReplacementDdl() throws Exception {
        try(var f=new Phase07ProvisioningFixture()) {
            var company=f.company();var store=f.store();var claim=f.claimOwned(store,company);assertTrue(store.fencePrevious(claim));var stale=store.prepare(claim);f.ingress(company);
            String schema="tenant_"+company.id().toString().replace("-","");long began=System.nanoTime();
            try(var connection=f.rawMigrationSession(stale);var sql=connection.createStatement()) {
                connection.setAutoCommit(false);sql.execute("CREATE TABLE "+schema+".deadline_probe(id integer)");
                // No TenantMigrationExecutor or Java watchdog participates in this raw job-login test.
                Thread.sleep(16000);assertThrows(java.sql.SQLException.class,()->sql.execute("SELECT 1"));
            }
            assertTrue(java.time.Duration.ofNanos(System.nanoTime()-began).toMillis()<19000);
            assertEquals(0,f.jdbc.queryForObject("SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relname='deadline_probe'",Integer.class,schema));
            store.retry(claim);store.maintenance();
            assertEquals("FENCED",f.jdbc.queryForObject("SELECT state FROM platform.tenant_provisioning_attempts WHERE id=?",String.class,stale.id()));
            assertEquals(0,f.jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE usename=?",Integer.class,"hich_t_m_"+company.id().toString().replace("-","")+"_g"+stale.generation()));
            // Advance only the owned synthetic retry's test schedule, preserving the real claim counter.
            f.jdbc.update("UPDATE billing.provisioning_outbox SET next_at=clock_timestamp() WHERE id=? AND state='RETRY'",claim.event());
            var replacement=f.claimOwned(store,company);assertTrue(store.fencePrevious(replacement));var current=store.prepare(replacement);assertTrue(current.generation()>stale.generation());
            assertThrows(IllegalStateException.class,()->store.migrate(stale,java.time.Duration.ofSeconds(20),java.time.Duration.ofSeconds(15)));
            assertEquals(com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Progress.RESUMABLE,store.reconcile(current));
            store.migrate(current,java.time.Duration.ofSeconds(20),java.time.Duration.ofSeconds(15));assertTrue(store.fenceMigration(current));
            assertEquals(com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Progress.MIGRATED,store.reconcile(current));
            assertEquals(com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Finalization.COMPLETED,store.finalizeAtomically(current));
        }
    }

    @Test void overlappingProductsSerializeIntoOneCompanySchemaWithoutReplayingMigrations() throws Exception {
        try(var f=new Phase07ProvisioningFixture()) {
            var company=f.company();var first=f.store();var attempt=f.migrated(company,first);var second=f.store();
            try(var salon=new com.saaserp.erp.platform.billing.infrastructure.ScopedPaidCompanyFixture(f.jdbc,company.purchaser(),company.id(),false,"salon",false)) {
                assertEquals(TenantProvisioningWorker.Result.IDLE,new TenantProvisioningWorker(second).runOnce());
                assertEquals(com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Finalization.COMPLETED,first.finalizeAtomically(attempt));
                f.jdbc.update("UPDATE platform.company_profiles SET selected_product_id=(SELECT id FROM platform.catalog_products WHERE code='salon') WHERE company_id=?",company.id());
                assertEquals(TenantProvisioningWorker.Result.COMPLETED,new TenantProvisioningWorker(second).runOnce());
                assertEquals(1,f.jdbc.queryForObject("SELECT count(*) FROM pg_namespace WHERE nspname=?",Integer.class,"tenant_"+company.id().toString().replace("-","")));
                assertEquals(2,f.jdbc.queryForObject("SELECT count(*) FROM platform.tenant_product_resources WHERE company_id=? AND state='READY'",Integer.class,company.id()));
                assertEquals(2,f.jdbc.queryForObject("SELECT count(*) FROM billing.tenant_activation_receipts WHERE company_id=?",Integer.class,company.id()));
                assertEquals(0,f.jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE usename LIKE ?",Integer.class,"hich_t_m_"+company.id().toString().replace("-","")+"_g%"));
            }
        }
    }

    @Test void unknownCommittedObjectsPersistQuarantineAndRemainInaccessibleWithoutDataDeletion() throws Exception {
        try(var f=new Phase07ProvisioningFixture()) {
            var company=f.company();var store=f.store();var claim=f.claimOwned(store,company);assertTrue(store.fencePrevious(claim));var attempt=store.prepare(claim);f.ingress(company);
            String schema="tenant_"+company.id().toString().replace("-","");
            try(var c=f.rawMigrationSession(attempt);var q=c.createStatement()){q.execute("CREATE TABLE "+schema+".unknown_recovery_object(id integer)");}
            assertTrue(store.fenceMigration(attempt));assertEquals(com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Progress.QUARANTINED,store.reconcile(attempt));store.quarantine(attempt);
            assertEquals("QUARANTINED",f.jdbc.queryForObject("SELECT state FROM platform.tenant_registry WHERE company_id=?",String.class,company.id()));
            assertEquals(1,f.jdbc.queryForObject("SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relname='unknown_recovery_object'",Integer.class,schema));
            assertEquals(0,f.jdbc.queryForObject("SELECT count(*) FROM platform.tenant_runtime_credentials WHERE company=? AND state='ACTIVE'",Integer.class,company.id()));
            assertNull(new org.springframework.jdbc.core.JdbcTemplate(f.f.runtime).queryForObject("SELECT platform.tenant_erp_route(?,'mobile_shop')",java.util.UUID.class,company.hostname()));
            try(var runtime=f.runtime()){assertThrows(org.springframework.security.access.AccessDeniedException.class,()->runtime.readiness(f.employee(company),"mobile_shop"));}
        }
    }
}
