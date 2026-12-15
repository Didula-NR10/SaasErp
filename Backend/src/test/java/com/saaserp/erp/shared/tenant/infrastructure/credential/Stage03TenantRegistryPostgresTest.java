package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import com.saaserp.erp.platform.billing.infrastructure.ScopedPaidCompanyFixture;
import com.saaserp.erp.platform.tenancy.infrastructure.JdbcTenantInitializationRepository;
import com.saaserp.erp.platform.tenancy.domain.*;
import com.saaserp.erp.shared.tenant.domain.TenantSchemaIdentifier;
import static org.junit.jupiter.api.Assertions.*;

/** Real restricted logins. Tenant DDL is rolled back; committed registry fixtures are removed by exact IDs. */
class Stage03TenantRegistryPostgresTest {
    TenantCredentialDatabaseFixture f;
    JdbcTemplate jdbc;
    JdbcTenantInitializationRepository repository;
    ScopedPaidCompanyFixture paid;
    UUID account,company,plan;
    Boolean supported;
    String planState;
    String host;
    @BeforeEach void seed(TestInfo info) throws Exception {
        f=new TenantCredentialDatabaseFixture();jdbc=new JdbcTemplate(f.migration);
        repository=new JdbcTenantInitializationRepository(f.issuer,f::verify);
        assertEquals("hich_erp_test",jdbc.queryForObject("SELECT current_database()",String.class));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='provisioning_security' AND p.proname='initialize_tenant_foundation'",Integer.class));
        supported=jdbc.queryForObject("SELECT provisioning_supported FROM platform.catalog_products WHERE code='mobile_shop'",Boolean.class);
        jdbc.execute("ALTER TABLE platform.catalog_products DISABLE TRIGGER catalog_products_controlled_mutation");
        try{jdbc.update("UPDATE platform.catalog_products SET provisioning_supported=true WHERE code='mobile_shop'");}
        finally{jdbc.execute("ALTER TABLE platform.catalog_products ENABLE TRIGGER catalog_products_controlled_mutation");}
        plan=jdbc.queryForObject("SELECT v.id FROM platform.catalog_plan_versions v JOIN platform.catalog_plan_families f ON f.id=v.plan_family_id JOIN platform.catalog_products p ON p.id=f.product_id WHERE p.code='mobile_shop' AND f.code='plus' ORDER BY v.version_number DESC LIMIT 1",UUID.class);
        planState=jdbc.queryForObject("SELECT state FROM platform.catalog_plan_versions WHERE id=?",String.class,plan);
        jdbc.execute("ALTER TABLE platform.catalog_plan_versions DISABLE TRIGGER catalog_plan_versions_immutable");
        try{jdbc.update("UPDATE platform.catalog_plan_versions SET state='PUBLISHED',published_at=clock_timestamp(),retired_at=NULL WHERE id=?",plan);}
        finally{jdbc.execute("ALTER TABLE platform.catalog_plan_versions ENABLE TRIGGER catalog_plan_versions_immutable");}
        account=UUID.randomUUID();company=info.getTestMethod().orElseThrow().getName().startsWith("unknownSchema")
                ? TenantCredentialDatabaseFixture.tenant(1).value() : UUID.fromString("03a00000-"+UUID.randomUUID().toString().substring(9));
        host="stage03-"+company+".example.test";
        jdbc.update("INSERT INTO platform.accounts(id,normalized_email,password_hash,status,email_verified,email_verified_at,privileged,mfa_required) VALUES(?,?,'$argon2id$synthetic','ACTIVE',true,clock_timestamp(),false,true)",account,"stage03-"+account+"@example.test");
        jdbc.update("INSERT INTO platform.auth_companies(id,hostname,status,entitled,mfa_required) VALUES(?,?,'ACTIVE',false,false)",company,host);
        jdbc.update("INSERT INTO platform.company_memberships(account_id,company_id,membership_status,auth_role,mfa_required) VALUES(?,?,'ACTIVE','OWNER',false)",account,company);
        jdbc.update("INSERT INTO platform.company_profiles(company_id,business_name,contact_email,address_line1,city,country_code,currency_code,timezone,subdomain,administrative_status,selected_product_id) SELECT ?,'Stage 03 fixture','fixture@example.test','Synthetic address','Synthetic city','LK','LKR','Asia/Colombo',?,'ACTIVE',p.id FROM platform.catalog_products p WHERE p.code='mobile_shop'",company,"stage03-"+company);
        paid=new ScopedPaidCompanyFixture(jdbc,account,company,false);
    }
    @AfterEach void cleanup() throws Exception {
        if(jdbc!=null&&company!=null) {
            for(String table:List.of("tenant_initialization_audit","tenant_initialization_receipts","tenant_product_resources","tenant_host_reservations","tenant_registry")) jdbc.update("DELETE FROM platform."+table+" WHERE company_id=?",company);
            if(paid!=null)paid.close();
            jdbc.update("DELETE FROM platform.company_profiles WHERE company_id=?",company);
            jdbc.update("DELETE FROM platform.company_memberships WHERE company_id=?",company);
            jdbc.update("DELETE FROM platform.auth_companies WHERE id=?",company);
            jdbc.update("DELETE FROM platform.accounts WHERE id=?",account);
        }
        if(jdbc!=null&&supported!=null) {
            jdbc.execute("ALTER TABLE platform.catalog_products DISABLE TRIGGER catalog_products_controlled_mutation");
            try{jdbc.update("UPDATE platform.catalog_products SET provisioning_supported=? WHERE code='mobile_shop'",supported);}
            finally{jdbc.execute("ALTER TABLE platform.catalog_products ENABLE TRIGGER catalog_products_controlled_mutation");}
        }
        if(jdbc!=null&&planState!=null) {
            jdbc.execute("ALTER TABLE platform.catalog_plan_versions DISABLE TRIGGER catalog_plan_versions_immutable");
            try{jdbc.update("UPDATE platform.catalog_plan_versions SET state=?,published_at=CASE WHEN ?='PUBLISHED' THEN published_at ELSE NULL END,retired_at=NULL WHERE id=?",planState,planState,plan);}
            finally{jdbc.execute("ALTER TABLE platform.catalog_plan_versions ENABLE TRIGGER catalog_plan_versions_immutable");}
        }
        if(f!=null)f.close();
    }
    String schema(){return TenantSchemaIdentifier.from(new com.saaserp.erp.shared.tenant.domain.TenantId(company)).value();}
    String initialize(Connection c)throws Exception {
        try(var q=c.prepareStatement("SELECT provisioning_security.initialize_tenant_foundation(?,?,?)")) {
            q.setObject(1,paid.event());q.setObject(2,paid.token());q.setObject(3,UUID.randomUUID());
            try(var r=q.executeQuery()){assertTrue(r.next());return r.getString(1);}
        }
    }
    Connection transaction()throws Exception {
        var c=f.issuer.getConnection();c.setAutoCommit(false);
        try(var q=c.createStatement()){q.execute("SET LOCAL statement_timeout='15s'");}return c;
    }
    @Test void reservationIsEventDerivedIdempotentAndDoesNotActivateAnything() {
        var a=repository.reserve(paid.event(),paid.token(),UUID.randomUUID());
        var b=repository.reserve(paid.event(),paid.token(),UUID.randomUUID());
        assertEquals(company,a.tenant().value());assertEquals(a,b);assertEquals(TenantFoundationState.RESERVED,a.foundation());
        assertEquals(TenantProductState.NOT_PROVISIONED,a.resource());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM platform.tenant_initialization_receipts WHERE company_id=?",Integer.class,company));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM platform.tenant_initialization_audit WHERE company_id=?",Integer.class,company));
        assertEquals("hich_issuer_test",jdbc.queryForObject("SELECT service_identity::text FROM platform.tenant_initialization_audit WHERE company_id=?",String.class,company));
        assertEquals("RESERVED",jdbc.queryForObject("SELECT state FROM platform.tenant_host_reservations WHERE company_id=?",String.class,company));
        assertEquals("PROCESSING",jdbc.queryForObject("SELECT state FROM billing.provisioning_outbox WHERE id=?",String.class,paid.event()));
        assertEquals("PENDING_READINESS",jdbc.queryForObject("SELECT state FROM billing.subscription_periods WHERE order_id=?",String.class,paid.order()));
        assertNull(jdbc.queryForObject("SELECT valid_from FROM billing.subscription_periods WHERE order_id=?",Object.class,paid.order()));
        assertNull(jdbc.queryForObject("SELECT to_regnamespace(?)::text",String.class,schema()));
    }
    @Test void initializationHasExactOwnershipNoLoginRolesAndNoRuntimeDataGrants()throws Exception {
        repository.reserve(paid.event(),paid.token(),UUID.randomUUID());
        try(var c=transaction()) {try {
            assertEquals("BASE_READY",initialize(c));
            String owner="hich_t_o_"+company.toString().replace("-","");
            try(var q=c.prepareStatement("SELECT pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname=?")){q.setString(1,schema());try(var r=q.executeQuery()){assertTrue(r.next());assertEquals(owner,r.getString(1));}}
            try(var q=c.prepareStatement("SELECT count(*) FROM pg_roles WHERE rolname=ANY(?) AND NOT rolcanlogin AND NOT rolinherit AND NOT rolsuper AND NOT rolcreatedb AND NOT rolcreaterole AND NOT rolreplication AND NOT rolbypassrls")){
                q.setArray(1,c.createArrayOf("text",new String[]{owner,"hich_t_r_"+company.toString().replace("-","")+"_g1","hich_t_m_"+company.toString().replace("-","")+"_g1"}));try(var r=q.executeQuery()){r.next();assertEquals(3,r.getInt(1));}}
            try(var q=c.prepareStatement("SELECT has_table_privilege(?,c.oid,'SELECT,INSERT,UPDATE,DELETE'),has_schema_privilege(?,n.oid,'CREATE') FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relname='_tenant_initialization'")){
                String runtime="hich_t_r_"+company.toString().replace("-","")+"_g1";q.setString(1,runtime);q.setString(2,runtime);q.setString(3,schema());try(var r=q.executeQuery()){r.next();assertFalse(r.getBoolean(1));assertFalse(r.getBoolean(2));}}
            assertEquals("BASE_READY",initialize(c));
            try(var q=c.prepareStatement("SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=?")){q.setString(1,schema());try(var r=q.executeQuery()){r.next();assertEquals(2,r.getInt(1));}}
        }finally{c.rollback();}}
        assertNull(jdbc.queryForObject("SELECT to_regnamespace(?)::text",String.class,schema()));
        assertEquals("RESERVED",jdbc.queryForObject("SELECT state FROM platform.tenant_registry WHERE company_id=?",String.class,company));
    }
    @Test void unknownSchemaIsQuarantinedWithoutAdoptionOrDataChanges() {
        String before=jdbc.queryForObject("SELECT oid::text||':'||nspowner::text FROM pg_namespace WHERE nspname=?",String.class,schema());
        var result=repository.reserve(paid.event(),paid.token(),UUID.randomUUID());
        assertEquals(TenantFoundationState.QUARANTINED,result.foundation());assertEquals(TenantProductState.QUARANTINED,result.resource());
        assertEquals(TenantFoundationState.QUARANTINED,repository.initialize(paid.event(),paid.token(),UUID.randomUUID()));
        assertEquals(before,jdbc.queryForObject("SELECT oid::text||':'||nspowner::text FROM pg_namespace WHERE nspname=?",String.class,schema()));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relname='business_probe'",Integer.class,schema()));
    }
    @Test void concurrentDuplicatePlansConvergeToOneCompanyAndReceipt()throws Exception {
        try(var workers=Executors.newFixedThreadPool(2)) {
            var start=new CountDownLatch(1);var jobs=new ArrayList<Future<?>>();
            for(int i=0;i<2;i++)jobs.add(workers.submit(()->{start.await();try{repository.reserve(paid.event(),paid.token(),UUID.randomUUID());}catch(IllegalStateException boundedConflict){assertTrue(boundedConflict.getMessage().startsWith("Tenant initialization rejected"));}return null;}));
            start.countDown();for(var job:jobs)job.get(20,TimeUnit.SECONDS);
        }
        repository.reserve(paid.event(),paid.token(),UUID.randomUUID());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM platform.tenant_registry WHERE company_id=?",Integer.class,company));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM platform.tenant_initialization_receipts WHERE event_id=?",Integer.class,paid.event()));
    }
    @Test void staleForgedOrRevokedAuthorityCannotInitialize() {
        assertThrows(IllegalStateException.class,()->repository.reserve(UUID.randomUUID(),paid.token(),UUID.randomUUID()));
        assertThrows(IllegalStateException.class,()->repository.reserve(paid.event(),UUID.randomUUID(),UUID.randomUUID()));
        repository.reserve(paid.event(),paid.token(),UUID.randomUUID());
        jdbc.update("UPDATE platform.accounts SET status='SUSPENDED' WHERE id=?",account);
        assertThrows(IllegalStateException.class,()->repository.initialize(paid.event(),paid.token(),UUID.randomUUID()));
        jdbc.update("UPDATE platform.accounts SET status='ACTIVE' WHERE id=?",account);
        jdbc.update("UPDATE billing.provisioning_outbox SET lease_until=clock_timestamp()-interval '1 second' WHERE id=?",paid.event());
        assertThrows(IllegalStateException.class,()->repository.initialize(paid.event(),paid.token(),UUID.randomUUID()));
        assertNull(jdbc.queryForObject("SELECT to_regnamespace(?)::text",String.class,schema()));
    }
    @Test void reservedHostnamesAndHostReassignmentReject() {
        jdbc.update("UPDATE platform.auth_companies SET hostname='api.example.test' WHERE id=?",company);
        assertThrows(IllegalStateException.class,()->repository.reserve(paid.event(),paid.token(),UUID.randomUUID()));
        jdbc.update("UPDATE platform.auth_companies SET hostname=? WHERE id=?",host,company);
        repository.reserve(paid.event(),paid.token(),UUID.randomUUID());
        jdbc.update("UPDATE platform.tenant_host_reservations SET state='HELD' WHERE company_id=?",company);
        assertEquals(TenantFoundationState.QUARANTINED,repository.reserve(paid.event(),paid.token(),UUID.randomUUID()).foundation());
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("UPDATE platform.tenant_host_reservations SET state='RESERVED' WHERE company_id=?",company));
    }
    @Test void manifestBindingsAndInvalidLifecycleTransitionsAreImmutable() {
        repository.reserve(paid.event(),paid.token(),UUID.randomUUID());
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("UPDATE platform.tenant_registry SET state='BASE_READY' WHERE company_id=?",company));
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("UPDATE platform.tenant_registry SET schema_name='public' WHERE company_id=?",company));
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("UPDATE platform.tenant_product_resources SET state='READY' WHERE company_id=?",company));
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("UPDATE platform.tenant_product_resources SET manifest_digest=repeat('a',64) WHERE company_id=?",company));
        assertEquals("NOT_PROVISIONED",jdbc.queryForObject("SELECT state FROM platform.tenant_product_resources WHERE company_id=?",String.class,company));
    }
    @Test void actualRuntimeLoginsCannotReadRegistryInvokeCapabilitiesOrManageSchemas()throws Exception {
        var job=f.create(1,com.saaserp.erp.shared.tenant.application.credential.CredentialBinding.Purpose.RUNTIME,true);
        var envelope=f.repository.active(job.binding().tenant()).orElseThrow();
        try(var secret=f.runtimeCipher.open(envelope,envelope.binding())) {
            char[] password=secret.copy();
            try(var tenant=DriverManager.getConnection(f.url,envelope.binding().login(),new String(password));var central=f.runtime.getConnection()) {
                for(Connection c:List.of(tenant,central))for(String sql:List.of("SELECT * FROM platform.tenant_registry","SELECT platform.reserve_tenant_resource(NULL,NULL,NULL)","SELECT provisioning_security.initialize_tenant_foundation(NULL,NULL,NULL)","CREATE SCHEMA stage03_forbidden"))
                    try(var q=c.createStatement()){assertEquals("42501",assertThrows(SQLException.class,()->q.execute(sql)).getSQLState());}
            }finally{Arrays.fill(password,'\0');}
        }
    }
    @Test void multipleProductsShareFoundationAndProductFailureDoesNotQuarantineAnotherProduct()throws Exception {
        var a=repository.reserve(paid.event(),paid.token(),UUID.randomUUID());
        Boolean salonSupported=jdbc.queryForObject("SELECT provisioning_supported FROM platform.catalog_products WHERE code='salon'",Boolean.class);
        UUID salonPlan=jdbc.queryForObject("SELECT v.id FROM platform.catalog_plan_versions v JOIN platform.catalog_plan_families f ON f.id=v.plan_family_id JOIN platform.catalog_products p ON p.id=f.product_id WHERE p.code='salon' ORDER BY v.version_number DESC LIMIT 1",UUID.class);
        String salonState=jdbc.queryForObject("SELECT state FROM platform.catalog_plan_versions WHERE id=?",String.class,salonPlan);
        jdbc.execute("ALTER TABLE platform.catalog_products DISABLE TRIGGER catalog_products_controlled_mutation");
        try{jdbc.update("UPDATE platform.catalog_products SET provisioning_supported=true WHERE code='salon'");}
        finally{jdbc.execute("ALTER TABLE platform.catalog_products ENABLE TRIGGER catalog_products_controlled_mutation");}
        jdbc.execute("ALTER TABLE platform.catalog_plan_versions DISABLE TRIGGER catalog_plan_versions_immutable");
        try{jdbc.update("UPDATE platform.catalog_plan_versions SET state='PUBLISHED',published_at=clock_timestamp(),retired_at=NULL WHERE id=?",salonPlan);}
        finally{jdbc.execute("ALTER TABLE platform.catalog_plan_versions ENABLE TRIGGER catalog_plan_versions_immutable");}
        try {
            jdbc.update("UPDATE platform.company_profiles SET selected_product_id=(SELECT id FROM platform.catalog_products WHERE code='salon') WHERE company_id=?",company);
            try(var second=new ScopedPaidCompanyFixture(jdbc,account,company,false,"salon")) {
                var b=repository.reserve(second.event(),second.token(),UUID.randomUUID());
                assertEquals(a.foundationJob(),b.foundationJob());assertEquals(a.tenant(),b.tenant());
                assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM platform.tenant_product_resources WHERE company_id=?",Integer.class,company));
                jdbc.update("UPDATE platform.tenant_product_resources SET state='QUARANTINED' WHERE company_id=? AND product_code='salon'",company);
                jdbc.update("UPDATE platform.company_profiles SET selected_product_id=(SELECT id FROM platform.catalog_products WHERE code='mobile_shop') WHERE company_id=?",company);
                try(var c=transaction()){try{assertEquals("BASE_READY",initialize(c));assertEquals("BASE_READY",initialize(c));}finally{c.rollback();}}
                assertEquals("NOT_PROVISIONED",jdbc.queryForObject("SELECT state FROM platform.tenant_product_resources WHERE company_id=? AND product_code='mobile_shop'",String.class,company));
                assertEquals("QUARANTINED",jdbc.queryForObject("SELECT state FROM platform.tenant_product_resources WHERE company_id=? AND product_code='salon'",String.class,company));
            }
        } finally {
            jdbc.update("UPDATE platform.company_profiles SET selected_product_id=(SELECT id FROM platform.catalog_products WHERE code='mobile_shop') WHERE company_id=?",company);
            jdbc.execute("ALTER TABLE platform.catalog_products DISABLE TRIGGER catalog_products_controlled_mutation");
            try{jdbc.update("UPDATE platform.catalog_products SET provisioning_supported=? WHERE code='salon'",salonSupported);}
            finally{jdbc.execute("ALTER TABLE platform.catalog_products ENABLE TRIGGER catalog_products_controlled_mutation");}
            jdbc.execute("ALTER TABLE platform.catalog_plan_versions DISABLE TRIGGER catalog_plan_versions_immutable");
            try{jdbc.update("UPDATE platform.catalog_plan_versions SET state=?,published_at=CASE WHEN ?='PUBLISHED' THEN published_at ELSE NULL END,retired_at=NULL WHERE id=?",salonState,salonState,salonPlan);}
            finally{jdbc.execute("ALTER TABLE platform.catalog_plan_versions ENABLE TRIGGER catalog_plan_versions_immutable");}
        }
    }
    @Test void auditFailureRollsBackReservationAndDoesNotConsumePaidTime() {
        String probe="stage03_audit_"+UUID.randomUUID().toString().replace("-","");
        jdbc.execute("CREATE FUNCTION platform."+probe+"() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'Synthetic Stage 03 audit rejection'; END; $$");
        try {
            jdbc.execute("CREATE TRIGGER "+probe+" BEFORE INSERT ON platform.tenant_initialization_audit FOR EACH ROW WHEN(NEW.company_id='"+company+"'::uuid) EXECUTE FUNCTION platform."+probe+"()");
            assertThrows(IllegalStateException.class,()->repository.reserve(paid.event(),paid.token(),UUID.randomUUID()));
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM platform.tenant_registry WHERE company_id=?",Integer.class,company));
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM platform.tenant_initialization_receipts WHERE event_id=?",Integer.class,paid.event()));
            assertEquals("PENDING_READINESS",jdbc.queryForObject("SELECT state FROM billing.subscription_periods WHERE order_id=?",String.class,paid.order()));
        } finally {jdbc.execute("DROP TRIGGER IF EXISTS "+probe+" ON platform.tenant_initialization_audit");jdbc.execute("DROP FUNCTION platform."+probe+"()");}
    }

    @Test void issuerCannotBypassFixedCapabilitiesWithRawDdlOrRoleAssumption()throws Exception {
        try(var c=f.issuer.getConnection()) {
            for(String sql:List.of("CREATE SCHEMA stage03_issuer_forbidden","CREATE ROLE stage03_issuer_forbidden NOLOGIN","SET ROLE hich_security_owner_test","SELECT * FROM platform.tenant_registry","INSERT INTO provisioning_security.authority_requests VALUES(gen_random_uuid(),gen_random_uuid(),1,clock_timestamp(),'PREPARED')"))
                try(var q=c.createStatement()){assertEquals("42501",assertThrows(SQLException.class,()->q.execute(sql)).getSQLState());}
        }
    }

}
