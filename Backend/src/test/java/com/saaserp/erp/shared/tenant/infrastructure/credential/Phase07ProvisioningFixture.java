package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.sql.*;
import java.util.*;
import com.zaxxer.hikari.*;
import org.postgresql.util.PasswordUtil;
import org.springframework.jdbc.core.JdbcTemplate;
import com.saaserp.erp.platform.billing.infrastructure.ScopedPaidCompanyFixture;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.identity.infrastructure.JdbcIdentityRepository;
import com.saaserp.erp.platform.tenancy.infrastructure.JdbcTenantProvisioningStore;
import com.saaserp.erp.shared.tenant.application.credential.CredentialBinding;

/** New owned synthetic fixtures only. Existing services, credentials, schemas and catalog rows are restored/preserved. */
final class Phase07ProvisioningFixture implements AutoCloseable {
    record Company(UUID id,UUID purchaser,String hostname,ScopedPaidCompanyFixture paid) { }
    final TenantCredentialDatabaseFixture f = new TenantCredentialDatabaseFixture();
    final JdbcTemplate jdbc = new JdbcTemplate(f.migration);
    final List<Company> companies=new ArrayList<>();
    final List<UUID> employees=new ArrayList<>();
    final List<HikariDataSource> sources=new ArrayList<>();
    final Map<String,Map<String,Object>> productBefore=new LinkedHashMap<>();
    final Map<UUID,Map<String,Object>> planBefore=new LinkedHashMap<>();
    final List<JdbcTenantProvisioningStore> stores=new ArrayList<>();
    final Properties consumer=new Properties();
    final Path catalogJournal=f.directory.resolve("phase07-catalog-before.properties");

    final Set<UUID> recoveryScope;
    final java.util.function.BiConsumer<UUID,UUID> companyJournal;
    final java.util.function.Consumer<UUID> accountJournal;
    Phase07ProvisioningFixture() throws Exception {this(null,(company,account)->{},account->{});}
    Phase07ProvisioningFixture(Set<UUID> scope,java.util.function.BiConsumer<UUID,UUID> companies,java.util.function.Consumer<UUID> accounts) throws Exception {
        recoveryScope=scope==null?null:Set.copyOf(scope);companyJournal=companies;accountJournal=accounts;
        Path file=f.directory.resolve("provisioner.properties");
        if(!Files.exists(file)) {
            byte[] entropy=new byte[32];new SecureRandom().nextBytes(entropy);String password=HexFormat.of().formatHex(entropy);Arrays.fill(entropy,(byte)0);
            String value="username=hich_provisioner_test\npassword="+password+"\n";
            Files.writeString(file,value,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);Files.setPosixFilePermissions(file,PosixFilePermissions.fromString("rw-------"));
            char[] secret=password.toCharArray();
            try(var c=f.harness.getConnection();var q=c.prepareStatement("SELECT tenant_admission.test_configure_provisioner(?)")) {
                f.verify(c);q.setString(1,PasswordUtil.encodeScramSha256(secret));q.execute();
            }finally{Arrays.fill(secret,'\0');}
        }
        TenantCredentialDatabaseFixture.requirePrivate(file,false);
        try(var in=Files.newInputStream(file)){consumer.load(in);}
        if(!"hich_provisioner_test".equals(consumer.getProperty("username"))||!consumer.getProperty("password","").matches("[a-f0-9]{64}"))throw new IllegalStateException("Private native consumer fixture rejected");
        restoreOrphanedCatalog();
        cleanupRetainedFixtures();
        for(String product:List.of("mobile_shop","salon")) {
            productBefore.put(product,jdbc.queryForMap("SELECT availability,provisioning_supported FROM platform.catalog_products WHERE code=?",product));
            UUID plan=jdbc.queryForObject("SELECT v.id FROM platform.catalog_plan_versions v JOIN platform.catalog_plan_families f ON f.id=v.plan_family_id JOIN platform.catalog_products p ON p.id=f.product_id WHERE p.code=? AND f.code='plus' ORDER BY v.version_number DESC LIMIT 1",UUID.class,product);
            planBefore.put(plan,jdbc.queryForMap("SELECT state,published_at,retired_at FROM platform.catalog_plan_versions WHERE id=?",plan));
        }
        saveCatalogJournal();
        for(var product:productBefore.keySet())mutateProduct(product,"AVAILABLE",true);
        for(UUID plan:planBefore.keySet()) {
            jdbc.execute("ALTER TABLE platform.catalog_plan_versions DISABLE TRIGGER catalog_plan_versions_immutable");
            try{jdbc.update("UPDATE platform.catalog_plan_versions SET state='PUBLISHED',published_at=clock_timestamp(),retired_at=NULL WHERE id=?",plan);}finally{jdbc.execute("ALTER TABLE platform.catalog_plan_versions ENABLE TRIGGER catalog_plan_versions_immutable");}
        }
    }
    private void saveCatalogJournal()throws Exception {
        var saved=new Properties();saved.setProperty("pid",Long.toString(ProcessHandle.current().pid()));
        saved.setProperty("started",ProcessHandle.current().info().startInstant().orElseThrow().toString());
        for(var row:productBefore.entrySet())for(var value:row.getValue().entrySet())saved.setProperty("product."+row.getKey()+"."+value.getKey(),String.valueOf(value.getValue()));
        for(var row:planBefore.entrySet())for(var value:row.getValue().entrySet())saved.setProperty("plan."+row.getKey()+"."+value.getKey(),value.getValue()==null?"":String.valueOf(value.getValue()));
        try(var out=Files.newOutputStream(catalogJournal,StandardOpenOption.CREATE_NEW)){saved.store(out,"Owned synthetic TEST catalog before-state");}
        Files.setPosixFilePermissions(catalogJournal,PosixFilePermissions.fromString("rw-------"));
        try(var channel=java.nio.channels.FileChannel.open(catalogJournal,StandardOpenOption.WRITE)){channel.force(true);}
    }
    private void restoreOrphanedCatalog()throws Exception {
        if(!Files.exists(catalogJournal))return;
        TenantCredentialDatabaseFixture.requirePrivate(catalogJournal,false);
        var saved=new Properties();try(var in=Files.newInputStream(catalogJournal)){saved.load(in);}
        var owner=ProcessHandle.of(Long.parseLong(saved.getProperty("pid")));
        if(owner.isPresent()&&owner.get().isAlive()&&owner.get().info().startInstant().map(i->i.toString().equals(saved.getProperty("started"))).orElse(true))throw new IllegalStateException("Native TEST fixture is still owned by a live process");
        cleanupRetainedFixtures();
        for(String product:List.of("mobile_shop","salon")){
            String prefix="product."+product+".";
            mutateProduct(product,Objects.requireNonNull(saved.getProperty(prefix+"availability")),Boolean.parseBoolean(saved.getProperty(prefix+"provisioning_supported")));
        }
        Set<UUID> plans=new LinkedHashSet<>();for(String key:saved.stringPropertyNames())if(key.startsWith("plan."))plans.add(UUID.fromString(key.substring(5,41)));
        for(UUID plan:plans){
            if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT FROM platform.catalog_plan_versions v JOIN platform.catalog_plan_families f ON f.id=v.plan_family_id JOIN platform.catalog_products p ON p.id=f.product_id WHERE v.id=? AND f.code='plus' AND p.code IN ('mobile_shop','salon'))",Boolean.class,plan)))throw new IllegalStateException("Owned TEST catalog journal scope rejected");
            String prefix="plan."+plan+".";
            String published=saved.getProperty(prefix+"published_at"),retired=saved.getProperty(prefix+"retired_at");
            jdbc.execute("ALTER TABLE platform.catalog_plan_versions DISABLE TRIGGER catalog_plan_versions_immutable");
            try{jdbc.update("UPDATE platform.catalog_plan_versions SET state=?,published_at=?,retired_at=? WHERE id=?",saved.getProperty(prefix+"state"),published.isEmpty()?null:Timestamp.valueOf(published),retired.isEmpty()?null:Timestamp.valueOf(retired),plan);}finally{jdbc.execute("ALTER TABLE platform.catalog_plan_versions ENABLE TRIGGER catalog_plan_versions_immutable");}
        }
        Files.delete(catalogJournal);
    }
    private void cleanupRetainedFixtures()throws Exception {
        if(recoveryScope!=null) {
            var all=jdbc.queryForList("SELECT company_id FROM platform.company_profiles WHERE business_name='Phase07 native fixture'",UUID.class);
            if(!recoveryScope.containsAll(all))throw new IllegalStateException("Unowned native fixture; scoped recovery rejected");
        }
        var retained=jdbc.queryForList("SELECT p.company_id FROM platform.company_profiles p JOIN platform.auth_companies c ON c.id=p.company_id WHERE p.company_id::text ~ '^04a00000-' AND p.business_name='Phase07 native fixture' AND c.hostname='phase07-'||p.company_id||'.example.test' AND NOT EXISTS(SELECT FROM billing.provisioning_outbox e JOIN billing.subscriptions s ON s.id=e.subscription_id JOIN platform.tenant_work_claims claim ON claim.event_id=e.id AND claim.claim_token=e.lease_token JOIN platform.tenant_workers w ON w.id=claim.worker WHERE s.company_id=p.company_id AND e.state='PROCESSING' AND e.lease_until>clock_timestamp() AND tenant_admission.backend_matches(w.backend_pid,w.backend_start,'hich_provisioner_test'::name)) ORDER BY p.created_at,p.company_id",UUID.class);
        for(UUID company:retained) {
            var accounts=jdbc.queryForList("SELECT account_id FROM platform.company_memberships WHERE company_id=?",UUID.class,company);
            try(var c=f.harness.getConnection();var q=c.prepareStatement("SELECT tenant_admission.test_cleanup_provisioning_company(?)")){f.verify(c);q.setObject(1,company);q.execute();}
            cleanupFinancial(company);
            jdbc.update("DELETE FROM platform.authentication_sessions WHERE company_id=?",company);
            jdbc.update("DELETE FROM platform.account_totp WHERE company_id=?",company);
            jdbc.update("DELETE FROM platform.webauthn_credentials WHERE company_id=?",company);
            jdbc.update("DELETE FROM platform.mfa_challenges WHERE transaction_id IN (SELECT id FROM platform.mfa_transactions WHERE company_id=?)",company);
            jdbc.update("DELETE FROM platform.mfa_transactions WHERE company_id=?",company);
            jdbc.update("DELETE FROM platform.company_profiles WHERE company_id=?",company);
            jdbc.update("DELETE FROM platform.company_memberships WHERE company_id=?",company);
            jdbc.update("DELETE FROM platform.auth_companies WHERE id=?",company);
            for(UUID account:accounts)jdbc.update("DELETE FROM platform.accounts WHERE id=? AND normalized_email LIKE 'phase07-%@example.test'",account);
        }
    }
    private void cleanupFinancial(UUID company) {
        new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(f.migration)).executeWithoutResult(tx->{
            for(String trigger:List.of("subscription_periods:billing_paid_period_immutable","payment_transactions:billing_payment_transactions_immutable","payhere_retrieval_evidence:billing_payhere_retrieval_immutable","provisioning_readiness_evidence:billing_readiness_evidence_immutable")){String[] parts=trigger.split(":");jdbc.execute("ALTER TABLE billing."+parts[0]+" DISABLE TRIGGER "+parts[1]);}
            try {
                jdbc.update("DELETE FROM billing.financial_audit_details WHERE order_id IN (SELECT id FROM billing.orders WHERE company_id=?)",company);
                jdbc.update("DELETE FROM billing.provisioning_readiness_evidence WHERE company_id=?",company);
                jdbc.update("DELETE FROM platform.tenant_work_claims WHERE event_id IN (SELECT e.id FROM billing.provisioning_outbox e JOIN billing.subscriptions s ON s.id=e.subscription_id WHERE s.company_id=?)",company);
                jdbc.update("DELETE FROM billing.provisioning_outbox WHERE subscription_id IN (SELECT id FROM billing.subscriptions WHERE company_id=?)",company);
                jdbc.update("DELETE FROM billing.subscription_periods WHERE company_id=?",company);
                jdbc.update("DELETE FROM billing.subscriptions WHERE company_id=?",company);
                jdbc.update("DELETE FROM billing.payment_transactions WHERE order_id IN (SELECT id FROM billing.orders WHERE company_id=?)",company);
                jdbc.update("DELETE FROM billing.payhere_retrieval_evidence WHERE attempt_id IN (SELECT a.id FROM billing.payment_attempts a JOIN billing.orders o ON o.id=a.order_id WHERE o.company_id=?)",company);
                jdbc.update("DELETE FROM billing.payment_attempts WHERE order_id IN (SELECT id FROM billing.orders WHERE company_id=?)",company);
                jdbc.update("DELETE FROM billing.orders WHERE company_id=?",company);
            }finally{for(String trigger:List.of("subscription_periods:billing_paid_period_immutable","payment_transactions:billing_payment_transactions_immutable","payhere_retrieval_evidence:billing_payhere_retrieval_immutable","provisioning_readiness_evidence:billing_readiness_evidence_immutable")){String[] parts=trigger.split(":");jdbc.execute("ALTER TABLE billing."+parts[0]+" ENABLE TRIGGER "+parts[1]);}}
        });
    }
    void mutateProduct(String product,String availability,boolean supported) {
        jdbc.execute("ALTER TABLE platform.catalog_products DISABLE TRIGGER catalog_products_controlled_mutation");
        try{jdbc.update("UPDATE platform.catalog_products SET availability=?,provisioning_supported=? WHERE code=?",availability,supported,product);}finally{jdbc.execute("ALTER TABLE platform.catalog_products ENABLE TRIGGER catalog_products_controlled_mutation");}
    }
    Company company() throws Exception {
        return company("mobile_shop");
    }
    Company company(String product) throws Exception {
        if(!List.of("mobile_shop","salon").contains(product))throw new IllegalArgumentException("Unsupported synthetic product");
        UUID id=UUID.fromString("04a00000-"+UUID.randomUUID().toString().substring(9)),owner=UUID.randomUUID();String hostname="phase07-"+id+".example.test";
        companyJournal.accept(id,owner);
        Company created=new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(f.migration)).execute(tx->{
        jdbc.update("INSERT INTO platform.accounts(id,normalized_email,password_hash,status,email_verified,email_verified_at,mfa_required) VALUES(?,?,'$argon2id$synthetic','ACTIVE',true,clock_timestamp(),false)",owner,"phase07-owner-"+owner+"@example.test");
        jdbc.update("INSERT INTO platform.auth_companies(id,hostname,status,entitled,mfa_required) VALUES(?,?,'ACTIVE',false,false)",id,hostname);
        jdbc.update("INSERT INTO platform.company_memberships(account_id,company_id,membership_status,auth_role,mfa_required) VALUES(?,?,'ACTIVE','OWNER',false)",owner,id);
        jdbc.update("INSERT INTO platform.company_profiles(company_id,business_name,contact_email,address_line1,city,country_code,currency_code,timezone,subdomain,administrative_status,selected_product_id) SELECT ?,'Phase07 native fixture','fixture@example.test','Synthetic address','Synthetic city','LK','LKR','Asia/Colombo',?,'ACTIVE',id FROM platform.catalog_products WHERE code=?",id,"phase07-"+id,product);
        var paid=new ScopedPaidCompanyFixture(jdbc,owner,id,false,product,false);
        return new Company(id,owner,hostname,paid);
        });
        companies.add(created);return created;
    }
    void ingress(Company company) throws Exception {
        try(var c=f.harness.getConnection();var q=c.prepareStatement("SELECT tenant_admission.test_attest_provisioning_ingress(?,?)")){
            f.verify(c);q.setObject(1,company.id);q.setString(2,"e".repeat(64));q.execute();
        }
    }
    com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Attempt migrated(Company company,JdbcTenantProvisioningStore store) throws Exception {
        var claim=claimOwned(store,company);if(!store.fencePrevious(claim))throw new IllegalStateException("Predecessor not fenced");
        var attempt=store.prepare(claim);ingress(company);
        if(store.reconcile(attempt)!=com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Progress.RESUMABLE)throw new IllegalStateException("Unexpected initial progress");
        store.migrate(attempt,java.time.Duration.ofSeconds(20),java.time.Duration.ofSeconds(15));
        if(!store.fenceMigration(attempt)||store.reconcile(attempt)!=com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Progress.MIGRATED)throw new IllegalStateException("Migration not reconciled");
        return attempt;
    }
    void activate(Company company,JdbcTenantProvisioningStore store)throws Exception {
        if(store.finalizeAtomically(migrated(company,store))!=com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Finalization.COMPLETED)throw new IllegalStateException("Native activation rejected");
    }
    SessionGrant employee(Company company) {
        UUID account=UUID.randomUUID();accountJournal.accept(account);employees.add(account);
        jdbc.update("INSERT INTO platform.accounts(id,normalized_email,password_hash,status,email_verified,email_verified_at,mfa_required) VALUES(?,?,'$argon2id$synthetic','ACTIVE',true,clock_timestamp(),false)",account,"phase07-user-"+account+"@example.test");
        jdbc.update("INSERT INTO platform.company_memberships(account_id,company_id,membership_status,auth_role,mfa_required) VALUES(?,?,'ACTIVE','EMPLOYEE',false)",account,company.id);
        return new JdbcIdentityRepository(new JdbcTemplate(f.runtime)).createGrant(account,1,company.hostname).orElseThrow();
    }
    SessionGrant manager(Company company) throws Exception {return factorUser(company,"MANAGER");}
    SessionGrant factorUser(Company company,String role) throws Exception {
        if(!Set.of("MANAGER","OWNER").contains(role))throw new IllegalArgumentException();
        UUID account=UUID.randomUUID();accountJournal.accept(account);employees.add(account);
        jdbc.update("UPDATE platform.auth_companies SET totp_allowed=true WHERE id=? AND NOT totp_allowed",company.id);
        jdbc.update("INSERT INTO platform.accounts(id,normalized_email,password_hash,status,email_verified,email_verified_at,mfa_required) VALUES(?,?,'$argon2id$synthetic','ACTIVE',true,clock_timestamp(),true)",account,"phase07-manager-"+account+"@example.test");
        jdbc.update("INSERT INTO platform.company_memberships(account_id,company_id,membership_status,auth_role,mfa_required,mfa_enrolled,totp_allowed) VALUES(?,?,'ACTIVE',?,true,true,true)",account,company.id,role);
        byte[] key=new byte[32];new SecureRandom().nextBytes(key);
        var crypto=new com.saaserp.erp.platform.identity.infrastructure.ProtectedFactorCryptography("native","native:"+Base64.getEncoder().encodeToString(key));Arrays.fill(key,(byte)0);
        String secret=crypto.newTotpSecret();String context="totp:"+account+":"+company.id;
        jdbc.update("INSERT INTO platform.account_totp(account_id,company_id,secret_ciphertext,enabled) VALUES(?,?,?,true)",account,company.id,crypto.seal(context,secret));
        var server=new JdbcTemplate(f.runtime);
        var repository=new com.saaserp.erp.platform.identity.infrastructure.JdbcProtectionRepository(server,new org.springframework.jdbc.datasource.DataSourceTransactionManager(f.runtime));
        String binding=crypto.digest(crypto.randomToken());UUID transaction=repository.begin(account,1,company.hostname,binding);
        var otp=new com.eatthepath.otp.TimeBasedOneTimePasswordGenerator();
        var instant=java.time.Instant.now();String code=otp.generateOneTimePasswordString(new javax.crypto.spec.SecretKeySpec(org.bouncycastle.util.encoders.Base32.decode(secret),otp.getAlgorithm()),instant);
        long step=crypto.matchingTotpStep(crypto.open(context,server.queryForObject("SELECT secret_ciphertext FROM platform.account_totp WHERE account_id=? AND company_id=?",String.class,account,company.id)),code,instant);
        if(step<0)throw new IllegalStateException("Native fixture OTP did not verify");
        return repository.atomic(()->{
            var state=repository.state(transaction,binding,company.hostname,true);
            if(!repository.acceptTotp(state,step,false))throw new IllegalStateException("Native fixture OTP replay rejected");
            repository.verified(state,"TOTP");return repository.finish(repository.state(transaction,binding,company.hostname,true));
        });
    }
    com.saaserp.erp.platform.tenancy.infrastructure.JdbcTenantResourceQueries runtime() throws Exception {
        var admission=f.admission(8,0,"true".equals(System.getenv("HICH_TEST_BASELINE_POLICY"))?1:2);
        var control=f.controls.getLast();
        var runtimeCipher=new TenantCredentialCipher(f.keys(CredentialBinding.Purpose.RUNTIME,control),java.time.Clock.systemUTC());
        var identities=new JdbcIdentityRepository(new JdbcTemplate(control));
        var fence=new com.saaserp.erp.platform.tenancy.infrastructure.JdbcTenantOperationFence(control,identities);
        var authority=new FencedRuntimeCredentialAuthority(fence,new JdbcRuntimeCredentialRepository(control,"hich_erp_test"),runtimeCipher);
        var factory=new com.saaserp.erp.shared.tenant.infrastructure.persistence.HikariTenantRuntimePoolFactory(runtimeCipher,(binding,password)->{
            var c=DriverManager.getConnection(f.url,binding.login(),new String(password));try{f.verify(c);return c;}catch(Exception bad){c.close();throw new SQLException("Pinned runtime transport rejected");}
        },"true".equals(System.getenv("HICH_TEST_BASELINE_POLICY"))?2:8);
        var provider=new com.saaserp.erp.shared.tenant.infrastructure.pool.BoundedTenantConnectionProvider(authority,admission,factory);f.providers.add(provider);
        return new com.saaserp.erp.platform.tenancy.infrastructure.JdbcTenantResourceQueries(provider,fence);
    }
    long reconcileWorkload(Company company) throws Exception {
        if(!companies.contains(company))throw new IllegalArgumentException("Unowned synthetic company");
        var tenant=new com.saaserp.erp.shared.tenant.domain.TenantId(company.id());
        String schema=com.saaserp.erp.shared.tenant.domain.TenantSchemaIdentifier.from(tenant).value();
        var envelope=f.repository.active(tenant).orElseThrow();
        try(var secret=f.runtimeCipher.open(envelope,envelope.binding())) {
            char[] password=secret.copy();
            try(var c=DriverManager.getConnection(f.url,envelope.binding().login(),new String(password))) {
                f.verify(c);
                try(var q=c.prepareStatement("SELECT count(*),count(*) FILTER (WHERE company_marker=? AND quantity=version),coalesce(sum(version),0) FROM "+schema+".business_probe")) {
                    q.setObject(1,company.id());q.setQueryTimeout(2);
                    try(var r=q.executeQuery()){
                        if(!r.next()||r.getLong(1)!=128||r.getLong(2)!=128)throw new IllegalStateException("Synthetic workload reconciliation failed");
                        return r.getLong(3);
                    }
                }
            }finally{Arrays.fill(password,'\0');}
        }
    }
    void workload(Company company)throws Exception {
        try(var c=f.harness.getConnection();var q=c.prepareStatement("SELECT tenant_admission.test_initialize_provisioning_workload(?)")){f.verify(c);q.setObject(1,company.id);q.execute();}
    }
    JdbcTenantProvisioningStore store() throws Exception {
        return store(null);
    }
    JdbcTenantProvisioningStore store(java.util.concurrent.CountDownLatch ingressGate) throws Exception {
        return store(ingressGate,false);
    }
    JdbcTenantProvisioningStore store(boolean core) throws Exception { return store(null,core); }
    private JdbcTenantProvisioningStore store(java.util.concurrent.CountDownLatch ingressGate,boolean core) throws Exception {
        var consumerPool=f.source(consumer.getProperty("username"),consumer.getProperty("password"),"phase07-consumer");sources.add(consumerPool);
        var cfg=new HikariConfig();cfg.setJdbcUrl(f.url);cfg.setUsername(f.fixture.getProperty("issuerUser"));cfg.setPassword(f.fixture.getProperty("issuerPassword"));
        cfg.setMaximumPoolSize(1);cfg.setMinimumIdle(0);cfg.setConnectionTimeout(1000);cfg.setValidationTimeout(500);cfg.setInitializationFailTimeout(-1);
        cfg.setConnectionInitSql(JdbcTenantProvisioningStore.ISSUER_INIT);cfg.addDataSourceProperty("sslmode","disable");cfg.addDataSourceProperty("connectTimeout","1");cfg.addDataSourceProperty("socketTimeout","15");
        var issuer=new HikariDataSource(cfg);sources.add(issuer);
        var runtime=material(CredentialBinding.Purpose.RUNTIME);var migration=material(CredentialBinding.Purpose.MIGRATION);
        var store=new JdbcTenantProvisioningStore(consumerPool,issuer,runtime,migration,(binding,password)->{
            if(ingressGate!=null)try{if(!ingressGate.await(15,java.util.concurrent.TimeUnit.SECONDS))throw new SQLException("External ingress attestation timed out");}
            catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new SQLException("External ingress attestation interrupted",interrupted);}
            var p=new Properties();p.setProperty("user",binding.login());p.setProperty("password",new String(password));p.setProperty("sslmode","disable");p.setProperty("connectTimeout","1");p.setProperty("socketTimeout","15");
            var c=DriverManager.getConnection(f.url,p);try{f.verify(c);return c;}catch(Exception e){c.close();throw new SQLException("Pinned native migration transport rejected");}
        },f::verify,f::verify,core);stores.add(store);return store;
    }
    JdbcCredentialKeys.Material material(CredentialBinding.Purpose purpose) throws Exception {
        var keys=f.keys(purpose);return new JdbcCredentialKeys.Material(){public String activeVersion(){return keys.activeVersion();}public javax.crypto.SecretKey resolve(String version){return keys.resolve(version);}};
    }
    com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Claim claimOwned(JdbcTenantProvisioningStore store,Company expected) {
        for(int delivery=0;delivery<25;delivery++) {
            var claim=store.claim().orElseThrow();
            if(claim.event().equals(expected.paid.event()))return claim;
            Boolean quarantined=jdbc.queryForObject("SELECT EXISTS(SELECT FROM billing.provisioning_outbox e JOIN billing.subscriptions s ON s.id=e.subscription_id JOIN platform.company_profiles p ON p.company_id=s.company_id JOIN platform.tenant_registry r ON r.company_id=s.company_id WHERE e.id=? AND p.business_name='Phase07 native fixture' AND p.company_id::text ~ '^0[456]a00000-' AND r.state='QUARANTINED')",Boolean.class,claim.event());
            if(!Boolean.TRUE.equals(quarantined))throw new IllegalStateException("Unexpected existing delivery; native fixture refuses to consume it");
            store.retry(claim); // Actual bounded failure acknowledgement; no target readiness or payment is fabricated.
        }
        throw new IllegalStateException("Native fixture delivery bound exceeded");
    }
    Connection rawMigrationSession(com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Attempt attempt) throws Exception {
        UUID job=jdbc.queryForObject("SELECT migration_job FROM platform.tenant_provisioning_attempts WHERE id=?",UUID.class,attempt.id());
        try(var c=f.issuer.getConnection();var q=c.createStatement()) {
            q.execute("SET statement_timeout='15s'");try(var start=c.prepareStatement("SELECT platform.start_tenant_migration_step(?,15000)")){start.setObject(1,attempt.id());start.execute();}
        }
        var binding=f.control.binding(job);f.control.stage(job,new TenantCredentialIssuer(f.migrationCipher).issue(binding));f.control.activate(job);
        try(var c=f.issuer.getConnection();var q=c.prepareStatement("SELECT provisioning_security.configure_migration_step(?)")){q.setObject(1,attempt.id());q.execute();}
        var encrypted=new JdbcTemplate(f.issuer).queryForObject("SELECT * FROM provisioning_security.load_migration_credential(?)",(r,n)->new com.saaserp.erp.shared.tenant.application.credential.EncryptedCredential(binding,r.getString("key_version"),r.getBytes("nonce"),r.getBytes("ciphertext")),job);
        try(var secret=f.migrationCipher.open(encrypted,binding)) {
            char[] password=secret.copy();try {
                var c=DriverManager.getConnection(f.url,binding.login(),new String(password));
                try{f.verify(c);try(var q=c.prepareStatement("SELECT tenant_admission.bind_provisioning_step(?)")){q.setObject(1,attempt.id());q.execute();}try(var q=c.createStatement()){q.execute("SET ROLE "+binding.login().replace("_m_","_o_").replaceFirst("_g[0-9]+$",""));}return c;}
                catch(Exception failed){c.close();throw failed;}
            }finally{Arrays.fill(password,'\0');}
        }
    }
    String migrationMetadata(com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.Attempt attempt) throws Exception {
        UUID job=jdbc.queryForObject("SELECT migration_job FROM platform.tenant_provisioning_attempts WHERE id=?",UUID.class,attempt.id());
        var encrypted=new JdbcTemplate(f.issuer).queryForObject("SELECT * FROM provisioning_security.load_migration_credential(?)",(r,n)->new com.saaserp.erp.shared.tenant.application.credential.EncryptedCredential(
            new com.saaserp.erp.shared.tenant.application.credential.CredentialBinding(new com.saaserp.erp.shared.tenant.domain.TenantId(r.getObject("company_id",UUID.class)),"hich_erp_test",CredentialBinding.Purpose.MIGRATION,r.getLong("generation"),r.getTimestamp("expires_at").toInstant()),r.getString("key_version"),r.getBytes("nonce"),r.getBytes("ciphertext")),job);
        try(var secret=f.migrationCipher.open(encrypted,encrypted.binding())) {
            char[] password=secret.copy();
            try(var c=java.sql.DriverManager.getConnection(f.url,encrypted.binding().login(),new String(password));var q=c.createStatement()) {
                f.verify(c);String schema="tenant_"+encrypted.binding().tenant().value().toString().replace("-","");
                q.execute("SET ROLE "+encrypted.binding().login().replace("_m_","_o_").replaceFirst("_g[0-9]+$",""));
                StringBuilder result=new StringBuilder();
                for(String sql:List.of("SELECT version,type,script,checksum,installed_by,success FROM "+schema+".flyway_schema_history ORDER BY installed_rank",
                    "SELECT c.relname,c.relkind,pg_get_userbyid(c.relowner) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='"+schema+"' ORDER BY c.relname",
                    "SELECT a.attname,a.atttypid::regtype FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='"+schema+"' AND a.attnum>0 AND NOT a.attisdropped ORDER BY c.relname,a.attnum")) {
                    try(var r=q.executeQuery(sql)){while(r.next()){for(int i=1;i<=r.getMetaData().getColumnCount();i++)result.append(r.getObject(i)).append('|');result.append('\n');}}
                }
                return result.toString();
            } finally {Arrays.fill(password,'\0');}
        }
    }
    private static Exception collect(Exception root,Exception next){if(root==null)return next;root.addSuppressed(next);return root;}
    @Override public void close() throws Exception {
        Exception failure=null;
        for(var store:stores)try{store.close();}catch(Exception e){failure=collect(failure,e);}
        for(var source:sources)try{source.close();}catch(Exception e){failure=collect(failure,e);}
        try{f.cleanup();}catch(Exception e){failure=collect(failure,e);}
        for(var company:companies.reversed()) {
            try {
            jdbc.update("UPDATE platform.auth_companies SET hostname=? WHERE id=? AND hostname=?",company.hostname(),company.id(),"changed-"+company.hostname());
            try(var c=f.harness.getConnection();var q=c.prepareStatement("SELECT tenant_admission.test_cleanup_provisioning_company(?)")){f.verify(c);q.setObject(1,company.id);q.execute();}
            jdbc.update("DELETE FROM platform.authentication_sessions WHERE company_id=?",company.id);
            jdbc.update("DELETE FROM platform.mfa_challenges WHERE transaction_id IN (SELECT id FROM platform.mfa_transactions WHERE company_id=?)",company.id);
            jdbc.update("DELETE FROM platform.account_totp WHERE company_id=?",company.id);
            jdbc.update("DELETE FROM platform.webauthn_credentials WHERE company_id=?",company.id);
            jdbc.update("DELETE FROM platform.mfa_transactions WHERE company_id=?",company.id);
            company.paid.close();
            jdbc.update("DELETE FROM platform.company_profiles WHERE company_id=?",company.id);
            jdbc.update("DELETE FROM platform.company_memberships WHERE company_id=?",company.id);
            jdbc.update("DELETE FROM platform.auth_companies WHERE id=?",company.id);
            jdbc.update("DELETE FROM platform.accounts WHERE id=?",company.purchaser);
            }catch(Exception e){failure=collect(failure,e);}
        }
        if(failure==null)for(UUID account:employees)try{jdbc.update("DELETE FROM platform.accounts WHERE id=?",account);}catch(Exception e){failure=collect(failure,e);}
        for(var plan:planBefore.entrySet()) {
            try {
                jdbc.execute("ALTER TABLE platform.catalog_plan_versions DISABLE TRIGGER catalog_plan_versions_immutable");
                try{jdbc.update("UPDATE platform.catalog_plan_versions SET state=?,published_at=?,retired_at=? WHERE id=?",plan.getValue().get("state"),plan.getValue().get("published_at"),plan.getValue().get("retired_at"),plan.getKey());}
                finally{jdbc.execute("ALTER TABLE platform.catalog_plan_versions ENABLE TRIGGER catalog_plan_versions_immutable");}
            }catch(Exception e){failure=collect(failure,e);}
        }
        for(var product:productBefore.entrySet())try{mutateProduct(product.getKey(),(String)product.getValue().get("availability"),(Boolean)product.getValue().get("provisioning_supported"));}catch(Exception e){failure=collect(failure,e);}
        try{f.close();}catch(Exception e){failure=collect(failure,e);}
        if(failure!=null)throw failure;
        Files.deleteIfExists(catalogJournal);
    }
}
