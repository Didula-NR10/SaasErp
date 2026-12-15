package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import com.zaxxer.hikari.*;
import com.saaserp.erp.shared.tenant.application.*;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.domain.TenantId;
import com.saaserp.erp.shared.tenant.infrastructure.pool.*;
import com.saaserp.erp.shared.tenant.infrastructure.persistence.HikariTenantRuntimePoolFactory;

/** Trusted isolated integration harness only; never included in the application artifact. */
final class TenantCredentialDatabaseFixture implements AutoCloseable {
    record Job(UUID id,CredentialBinding binding){}
    static boolean baselinePolicy(){return "true".equals(System.getenv("HICH_TEST_BASELINE_POLICY"));}
    static int companyPhysicalLimit(){return baselinePolicy()?2:8;}
    static int globalPhysicalLimit(){return baselinePolicy()?24:56;}
    final Properties fixture=new Properties();
    final Path directory;
    final String version,url,host;
    final HikariDataSource runtime,issuer,harness,migration;
    final JdbcTenantCredentialControl control;
    final JdbcRuntimeCredentialRepository repository;
    final TenantCredentialCipher runtimeCipher,migrationCipher;
    final AtomicBoolean principalCurrent=new AtomicBoolean(true);
    final Set<TenantId> allowed=java.util.concurrent.ConcurrentHashMap.newKeySet();
    final List<Job> jobs=new ArrayList<>();
    final List<BoundedTenantConnectionProvider> providers=new ArrayList<>();
    final List<HikariDataSource> controls=new ArrayList<>();
    final List<UUID> instances=new ArrayList<>();

    TenantCredentialDatabaseFixture() throws Exception {
        for(int i=1;i<=12;i++)allowed.add(tenant(i));
        directory=Path.of(required("HICH_TENANT_TEST_DIRECTORY"));
        requirePrivate(directory,true);Path properties=directory.resolve("control.properties");requirePrivate(properties,false);
        try(var input=Files.newInputStream(properties)){fixture.load(input);}
        if(!"hich_erp_test".equals(fixture.getProperty("database"))||!"hich_erp_test".equals(required("TEST_DB_NAME")))throw new IllegalStateException("Isolated fixture database required");
        host=required("TEST_DB_HOST");
        if(!host.equals("saas2-sonar-verification-db")&&!("true".equals(System.getenv("GITHUB_ACTIONS"))&&host.equals("localhost")))throw new IllegalStateException("Isolated fixture host required");
        url="jdbc:postgresql://"+host+":"+required("TEST_DB_PORT")+"/hich_erp_test";
        version=fixture.getProperty("keyVersion");
        runtime=source(required("TEST_DB_RUNTIME_USER"),required("TEST_DB_RUNTIME_PASSWORD"),"hich-credential-test-runtime");
        issuer=source(fixture.getProperty("issuerUser"),fixture.getProperty("issuerPassword"),"hich-credential-test-issuer");
        harness=source(fixture.getProperty("fixtureUser"),fixture.getProperty("fixturePassword"),"hich-credential-test-harness");
        migration=source(required("TEST_DB_MIGRATION_USER"),required("TEST_DB_MIGRATION_PASSWORD"),"hich-credential-test-nonce-migration");
        control=new JdbcTenantCredentialControl(issuer,this::verify);
        repository=new JdbcRuntimeCredentialRepository(runtime,"hich_erp_test");
        runtimeCipher=new TenantCredentialCipher(keys(CredentialBinding.Purpose.RUNTIME),Clock.systemUTC());
        migrationCipher=new TenantCredentialCipher(keys(CredentialBinding.Purpose.MIGRATION),Clock.systemUTC());
        try{awaitVerifiedSetup(runtime,this::verify);
            try(var c=runtime.getConnection();var q=c.createStatement();var r=q.executeQuery("SELECT to_regprocedure('platform.next_tenant_idle_reclaim(uuid)') IS NULL")){
                if(!r.next()||r.getBoolean(1)!=baselinePolicy())throw new IllegalStateException("Explicit TEST policy does not match installed migration");
            }
        }catch(Exception failure){runtime.close();issuer.close();harness.close();migration.close();throw failure;}
    }
    @FunctionalInterface interface SetupVerification {void verify(Connection connection)throws SQLException;}
    /** TEST startup only: permit a cold driver to initialize before measuring the unchanged admission limits. */
    static void awaitVerifiedSetup(HikariDataSource source,SetupVerification verification)throws SQLException{
        long deadline=System.nanoTime()+Duration.ofSeconds(5).toNanos();
        while(System.nanoTime()<deadline){
            try(var connection=source.getConnection()){
                verification.verify(connection);
                if(System.nanoTime()>=deadline)throw new SQLException("Isolated fixture startup deadline exceeded");
                return;
            }catch(SQLTransientConnectionException warming){/* Retry bounded cold pool startup; never bypass identity verification. */}
        }
        throw new SQLException("Isolated fixture startup unavailable");
    }
    static String required(String key){String value=System.getenv(key);if(value==null||value.isBlank())throw new IllegalStateException("Required isolated fixture configuration missing");return value;}
    static void requirePrivate(Path path,boolean folder)throws Exception{
        if(Files.isSymbolicLink(path)||!(folder?Files.isDirectory(path):Files.isRegularFile(path))
            ||!Files.getOwner(path).getName().equals(System.getProperty("user.name"))
            ||!Files.getPosixFilePermissions(path).equals(PosixFilePermissions.fromString(folder?"rwx------":"rw-------")))throw new IllegalStateException("Private test fixture required");
    }
    HikariDataSource source(String user,String password,String name){
        if(user==null||password==null||!password.matches("[a-f0-9]{64}"))throw new IllegalStateException("Restricted fixture credential required");
        var config=new HikariConfig();config.setJdbcUrl(url);config.setUsername(user);config.setPassword(password);
        config.setMaximumPoolSize(1);config.setMinimumIdle(0);config.setConnectionTimeout(1000);config.setValidationTimeout(500);config.setInitializationFailTimeout(-1);
        config.addDataSourceProperty("connectTimeout","1");config.addDataSourceProperty("socketTimeout","2");config.addDataSourceProperty("ApplicationName",name);
        // Explicit isolated TEST connector, never a production TLS-disable setting.
        config.addDataSourceProperty("sslmode","disable");return new HikariDataSource(config);
    }
    void verify(Connection connection)throws SQLException{
        try(var q=connection.prepareStatement("SELECT current_database()='hich_erp_test',current_setting('cluster_name')=?,host(inet_server_addr())=?,current_user=session_user")){
            q.setQueryTimeout(1);q.setString(1,fixture.getProperty("cluster"));q.setString(2,fixture.getProperty("serverAddress"));
            try(var r=q.executeQuery()){if(!r.next()||!r.getBoolean(1)||!r.getBoolean(2)||!r.getBoolean(3)||!r.getBoolean(4))throw new SQLException("Isolated fixture identity rejected");}
        }
    }
    JdbcCredentialKeys keys(CredentialBinding.Purpose purpose)throws Exception{
        return keys(purpose,purpose==CredentialBinding.Purpose.RUNTIME?runtime:migration);
    }
    JdbcCredentialKeys keys(CredentialBinding.Purpose purpose,javax.sql.DataSource source)throws Exception{
        Path file=directory.resolve("keys").resolve(purpose==CredentialBinding.Purpose.RUNTIME?"runtime.key":"migration.key");requirePrivate(file,false);
        byte[] encoded=Base64.getDecoder().decode(Files.readString(file));if(encoded.length!=32)throw new IllegalStateException("AES-256 test key required");
        SecretKey key=new SecretKeySpec(encoded,"AES");Arrays.fill(encoded,(byte)0);
        JdbcCredentialKeys.Material material=new JdbcCredentialKeys.Material(){public String activeVersion(){return version;}public SecretKey resolve(String v){if(!version.equals(v))throw new IllegalStateException("Key unavailable");return key;}};
        return new JdbcCredentialKeys("hich_erp_test",purpose,material,source);
    }
    static TenantId tenant(int index){return TenantId.parse("00000000-0000-0000-0000-000000000d"+String.format(Locale.ROOT,"%02d",index));}
    Job approve(TenantId tenant,CredentialBinding.Purpose purpose)throws SQLException{
        try(var c=harness.getConnection()){
            verify(c);
            try(var q=c.prepareStatement("SELECT * FROM tenant_admission.test_approve_credential(?,?,?)")){
                q.setObject(1,tenant.value());q.setString(2,purpose.name());q.setTimestamp(3,Timestamp.from(Instant.now().plusSeconds(3600)));
                try(var r=q.executeQuery()){if(!r.next())throw new SQLException();Job job=new Job(r.getObject("job_id",UUID.class),new CredentialBinding(tenant,"hich_erp_test",purpose,r.getLong("generation"),r.getTimestamp("expires_at").toInstant()));jobs.add(job);return job;}
            }
        }
    }
    Job create(int company,CredentialBinding.Purpose purpose,boolean activate)throws SQLException{
        Job job=approve(tenant(company),purpose);TenantCredentialCipher cipher=purpose==CredentialBinding.Purpose.RUNTIME?runtimeCipher:migrationCipher;
        control.stage(job.id(),new TenantCredentialIssuer(cipher).issue(job.binding()));if(activate)control.activate(job.id());return job;
    }
    JdbcTenantConnectionAdmission admission(int central,int workers,int count)throws SQLException{
        UUID random=UUID.randomUUID();UUID instance=UUID.fromString("02d00000-"+random.toString().substring(9));
        HikariDataSource source=source(required("TEST_DB_RUNTIME_USER"),required("TEST_DB_RUNTIME_PASSWORD"),"hich-credential-control-"+instance);source.setMaximumPoolSize(count);controls.add(source);instances.add(instance);
        return new JdbcTenantConnectionAdmission(source,instance,central,workers,count);
    }
    BoundedTenantConnectionProvider provider(JdbcTenantConnectionAdmission admission){
        TenantOperationFence fence=context->remaining->{
            // Explicit test-only trusted principal/permission state; existing production authentication is untouched.
            if(!principalCurrent.get()||!allowed.contains(context.tenantId()))throw new IllegalStateException("Test principal denied");
            return new TenantOperationFence.Lease(){boolean closed;public boolean current(){return !closed&&principalCurrent.get()&&allowed.contains(context.tenantId());}public void close(){closed=true;}};
        };
        var authority=new FencedRuntimeCredentialAuthority(fence,repository,runtimeCipher);
        var factory=new HikariTenantRuntimePoolFactory(runtimeCipher,(binding,password)->{
            Connection c=DriverManager.getConnection(url,binding.login(),new String(password));try{verify(c);return c;}catch(SQLException failure){c.close();throw failure;}
        },companyPhysicalLimit());
        var provider=new BoundedTenantConnectionProvider(authority,admission,factory);providers.add(provider);return provider;
    }
    static Connection borrow(BoundedTenantConnectionProvider provider,TenantId tenant)throws SQLException{try(var scope=TenantContextHolder.bind(new TenantContext(tenant))){return provider.getConnection(tenant.toString());}}
    void cleanup()throws Exception{
        principalCurrent.set(true);
        // Stop pool adders before NOLOGIN: otherwise an in-flight creation could
        // reserve capacity and then fail login, leaving an ambiguous unbound token.
        for(var provider:providers)provider.close();
        long drainDeadline=System.nanoTime()+Duration.ofSeconds(5).toNanos();
        while(providers.stream().anyMatch(p->!p.isLocallyDrained())&&System.nanoTime()<drainDeadline)Thread.sleep(10);
        for(Job job:jobs){var state=control.state(job.id());if(state!=JdbcTenantCredentialControl.State.APPROVED&&state!=JdbcTenantCredentialControl.State.REVOKED)control.revoke(job.id());}
        for(var source:controls)source.close();
        for(UUID instance:instances)try(var c=harness.getConnection();var q=c.prepareStatement("SELECT tenant_admission.test_cleanup_instance(?)")){q.setObject(1,instance);q.execute();}
        jobs.clear();providers.clear();controls.clear();instances.clear();
    }
    @Override public void close()throws Exception{try{cleanup();}finally{runtime.close();issuer.close();harness.close();migration.close();}}
}
