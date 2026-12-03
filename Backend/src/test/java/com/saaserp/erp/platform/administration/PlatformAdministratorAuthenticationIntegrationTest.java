package com.saaserp.erp.platform.administration;

import com.saaserp.erp.ErpApplication;
import com.saaserp.erp.platform.identity.domain.PlatformAuthenticatorAssurance;
import com.saaserp.erp.platform.identity.infrastructure.PlatformAdminRegistrationAssuranceVerifier;
import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.verifier.attestation.statement.packed.PackedAttestationStatementVerifier;
import com.webauthn4j.verifier.attestation.trustworthiness.certpath.DefaultCertPathTrustworthinessVerifier;
import com.webauthn4j.verifier.attestation.trustworthiness.self.DefaultSelfAttestationTrustworthinessVerifier;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.security.cert.TrustAnchor;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.*;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static com.saaserp.erp.platform.administration.SyntheticAdministratorAuthenticator.*;

@SpringBootTest(classes={ErpApplication.class,PlatformAdministratorAuthenticationIntegrationTest.TestTrust.class})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PlatformAdministratorAuthenticationIntegrationTest {
    private static final String RUN=UUID.randomUUID().toString();
    private static final String PASSWORD="Administrator synthetic test passphrase 924!";
    private static final String TOKEN="B".repeat(43);
    private static final long CATALOGUE_FIXTURE_LOCK=7310042002L;
    private static final String CATALOGUE_FIXTURE_DIGEST_PREFIX="c302a11c";
    @DynamicPropertySource static void configure(DynamicPropertyRegistry r) {
        r.add("app.security.origins",()->"https://admin.hich.com");
        r.add("app.security.session-namespace",()->"hich:test:platform:"+RUN);
    }
    @TestConfiguration(proxyBeanMethods=false)
    static class TestTrust {
        @Bean ConcurrentSessionLoadGate concurrentSessionLoadGate() {return new ConcurrentSessionLoadGate();}
        @Bean org.springframework.boot.web.servlet.FilterRegistrationBean<ConcurrentSessionLoadGate> concurrentSessionLoadGateRegistration(
                ConcurrentSessionLoadGate gate) {
            var registration=new org.springframework.boot.web.servlet.FilterRegistrationBean<>(gate);
            registration.setOrder(org.springframework.session.web.http.SessionRepositoryFilter.DEFAULT_ORDER+1);
            return registration;
        }
        @Bean @Primary WebAuthnManager syntheticAdministratorManager() throws Exception {
            var anchor=new TrustAnchor(certificate("root.pem"),null);
            com.webauthn4j.anchor.TrustAnchorRepository anchors=new com.webauthn4j.anchor.TrustAnchorRepository(){
                public Set<TrustAnchor> find(com.webauthn4j.data.attestation.authenticator.AAGUID a){return Set.of(anchor);}
                public Set<TrustAnchor> find(byte[] id){return Set.of(anchor);}
            };
            var paths=new DefaultCertPathTrustworthinessVerifier(anchors);
            // Test certificates have no online revocation service. Production configuration remains strict.
            paths.setRevocationCheckEnabled(false);
            var assurance=new PlatformAdminRegistrationAssuranceVerifier((a,be,bs)->{
                if(!AAGUID_VALUE.toString().equals(a)||be||bs)throw new IllegalArgumentException("Untrusted fixture");
                return PlatformAuthenticatorAssurance.EXTERNAL_FIDO2_DEVICE_BOUND;
            });
            return new WebAuthnManager(List.of(new PackedAttestationStatementVerifier()),paths,
                new DefaultSelfAttestationTrustworthinessVerifier(false),List.of(assurance),List.of(),new ObjectConverter());
        }
    }
    /** Forces both real Redis session snapshots to load before either request can rotate the key. */
    static final class ConcurrentSessionLoadGate extends org.springframework.web.filter.OncePerRequestFilter {
        volatile CyclicBarrier barrier;
        @Override protected void doFilterInternal(jakarta.servlet.http.HttpServletRequest request,
                jakarta.servlet.http.HttpServletResponse response,jakarta.servlet.FilterChain chain)
                throws jakarta.servlet.ServletException,java.io.IOException {
            CyclicBarrier current=barrier;
            if(current!=null&&request.getRequestURI().equals("/api/v1/platform/auth/login/verify")) {
                assertThat(request.getSession(false)).isNotNull();
                try {current.await(10,TimeUnit.SECONDS);}
                catch(InterruptedException interrupted) {
                    Thread.currentThread().interrupt();throw new jakarta.servlet.ServletException(interrupted);
                } catch(BrokenBarrierException|TimeoutException failure) {throw new jakarta.servlet.ServletException(failure);}
            }
            chain.doFilter(request,response);
        }
    }
    @Autowired MockMvc mvc;
    @Autowired ConcurrentSessionLoadGate concurrentSessionLoadGate;
    @Autowired JdbcTemplate runtime;
    @Autowired SessionRepository<? extends Session> sessions;
    @Value("${app.datasource.migration.url}") String url;
    @Value("${app.datasource.migration.username}") String user;
    @Value("${app.datasource.migration.password}") String databasePassword;
    private final JsonMapper json=JsonMapper.builder().build();
    private final Set<String> sessionIds=ConcurrentHashMap.newKeySet();
    private final Set<UUID> ceremonyIds=ConcurrentHashMap.newKeySet();
    private JdbcTemplate fixtures;
    private Connection catalogueFixtureLock;
    private boolean catalogueProvisioningChanged;
    private SyntheticAdministratorAuthenticator authenticator;
    private String email;
    private UUID account;
    private UUID bootstrap;
    private final Set<UUID> invitedAccounts=ConcurrentHashMap.newKeySet();
    private Connection bootstrapFixtureLock;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
    private record Browser(Cookie cookie,String csrf) {}
    private record Started(Browser browser,UUID id,String options) {}
    private record Authenticated(Browser browser,UUID session) {}

    @BeforeAll void trustedBootstrapAndActualHttpEnrollment() throws Exception {
        fixtures=new JdbcTemplate(new DriverManagerDataSource(url,user,databasePassword));
        assertThat(runtime.queryForObject("SELECT current_database()",String.class)).isEqualTo("hich_erp_test");
        bootstrapFixtureLock=fixtures.getDataSource().getConnection();
        try(var statement=bootstrapFixtureLock.createStatement();
            var result=statement.executeQuery("SELECT pg_advisory_lock(7310042001::bigint)")) {
            result.next();
        }
        cleanupAbandonedSyntheticAdministrators();
        authenticator=new SyntheticAdministratorAuthenticator();email="administrator-"+RUN+"@example.test";bootstrap=UUID.randomUUID();
        assertThat(fixtures.queryForObject("SELECT platform.initiate_first_administrator_bootstrap(?,?,?,?)",Boolean.class,
            bootstrap,digest(TOKEN),java.sql.Timestamp.from(Instant.now().plusSeconds(600)),UUID.randomUUID())).isTrue();
        Browser browser=csrf(null);
        var options=call("/bootstrap/enroll/options",browser,Map.of("token",TOKEN,"email",email)).andExpect(status().isOk()).andReturn();
        JsonNode challenge=body(options);
        call("/bootstrap/enroll",browser,Map.of("challengeId",challenge.required("id").asText(),"email",email,"password",PASSWORD,
            "token",TOKEN,"attestation",authenticator.registration(challenge.required("options").asText(),true))).andExpect(status().isOk());
        account=fixtures.queryForObject("SELECT id FROM platform.accounts WHERE normalized_email=?",UUID.class,email);
    }
    @AfterAll void cleanupOwnedFixtures() {
        try {
            for(String id:sessionIds)sessions.deleteById(id);
            if(fixtures==null)return;
            new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(fixtures.getDataSource())).execute(status->{
                fixtures.queryForObject("SELECT set_config('hich.security.actor_id',?,true)",String.class,
                    account==null?"00000000-0000-0000-0000-000000000000":account.toString());
                cleanupDatabase();return null;
            });
        } finally {
            if(bootstrapFixtureLock!=null) {
                try { bootstrapFixtureLock.close(); }
                catch(java.sql.SQLException failure) { throw new IllegalStateException("Unable to release administrator test fixture lock",failure); }
            }
        }
    }
    private void cleanupAbandonedSyntheticAdministrators() {
        var abandoned=fixtures.query("""
            SELECT a.id FROM platform.accounts a
            JOIN platform.platform_account_roles r ON r.account_id=a.id
            WHERE a.normalized_email LIKE 'administrator-%@example.test'
              AND r.role_code='PLATFORM_SUPER_ADMIN' AND r.active
            """,(row,index)->row.getObject(1,UUID.class));
        for(UUID staleAccount:abandoned) {
            account=staleAccount;
            invitedAccounts.clear();
            invitedAccounts.addAll(fixtures.query("""
                SELECT account_id FROM platform.platform_admin_invitations
                WHERE inviter_account_id=? AND account_id IS NOT NULL
                """,(row,index)->row.getObject(1,UUID.class),staleAccount));
            new org.springframework.transaction.support.TransactionTemplate(
                    new org.springframework.jdbc.datasource.DataSourceTransactionManager(fixtures.getDataSource()))
                .execute(status->{
                    fixtures.queryForObject("SELECT set_config('hich.security.actor_id',?,true)",String.class,staleAccount.toString());
                    cleanupDatabase();return null;
                });
            account=null;
            invitedAccounts.clear();
        }
    }
    private void cleanupDatabase() {
        for(UUID id:ceremonyIds)fixtures.update("DELETE FROM platform.administrator_ceremonies WHERE id=?",id);
        for(String id:sessionIds)sessions.deleteById(id);
        if(fixtures==null)return;
        if(account==null) {
            fixtures.update("DELETE FROM platform.platform_bootstrap_authorizations WHERE id=?",bootstrap);
            return;
        }
        fixtures.update("DELETE FROM platform.platform_dual_approvals WHERE requester_id=? OR approver_id=?",account,account);
        fixtures.update("DELETE FROM platform.platform_admin_invitations WHERE inviter_account_id=?",account);
        for(UUID invited:invitedAccounts) {
            fixtures.update("DELETE FROM platform.administrator_ceremonies WHERE account_id=?",invited);
            fixtures.update("DELETE FROM platform.platform_step_up_authorizations WHERE account_id=?",invited);
            fixtures.update("DELETE FROM platform.platform_admin_login_challenges WHERE account_id=?",invited);
            fixtures.update("DELETE FROM platform.platform_administrator_sessions WHERE account_id=?",invited);
            fixtures.update("DELETE FROM platform.platform_admin_credentials WHERE account_id=?",invited);
            fixtures.update("DELETE FROM platform.platform_account_roles WHERE account_id=?",invited);
            fixtures.update("DELETE FROM platform.accounts WHERE id=?",invited);
        }
        fixtures.update("DELETE FROM platform.administrator_ceremonies WHERE account_id=?",account);
        fixtures.update("DELETE FROM platform.platform_step_up_authorizations WHERE account_id=?",account);
        fixtures.update("DELETE FROM platform.platform_admin_login_challenges WHERE account_id=?",account);
        fixtures.update("DELETE FROM platform.platform_administrator_sessions WHERE account_id=?",account);
        fixtures.update("DELETE FROM platform.platform_bootstrap_authorizations WHERE id=? OR account_id=?",bootstrap,account);
        fixtures.update("DELETE FROM platform.platform_admin_credentials WHERE account_id=?",account);
        fixtures.update("DELETE FROM platform.platform_account_roles WHERE account_id=?",account);
        fixtures.update("DELETE FROM platform.accounts WHERE id=?",account);
    }
    @Test void stage07ExplicitBillingReadPermissionAllowsOnlyItsExactHttpBoundary() throws Exception {
        var authenticated=authenticate();
        String role="TEST_VERIFY_"+UUID.randomUUID().toString().replace("-","").substring(0,12).toUpperCase(Locale.ROOT);
        var fixtureTx=new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(fixtures.getDataSource()));
        fixtureTx.executeWithoutResult(tx->{
            fixtures.queryForObject("SELECT set_config('hich.security.actor_id',?,true)",String.class,account.toString());
            fixtures.update("INSERT INTO platform.authorization_roles(scope,code) VALUES('PLATFORM',?)",role);
            fixtures.update("INSERT INTO platform.authorization_role_permissions VALUES('PLATFORM',?,'platform.billing.orders.read')",role);
            fixtures.update("INSERT INTO platform.platform_account_roles(account_id,role_code,granted_by) VALUES(?,?,?)",account,role,account);
        });
        try {
            // Roll back only this HTTP read's transactional audit fixture; production privileges/triggers stay intact.
            new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(tx->{
                try {
                    var result=mvc.perform(request(get("/api/v1/platform/billing/orders").param("companyId",UUID.randomUUID().toString()).param("size","1"))
                        .cookie(authenticated.browser().cookie())).andExpect(status().isOk()).andReturn();
                    assertThat(body(result).path("size").asInt()).isEqualTo(1);
                    assertThat(body(result).path("total").asInt()).isZero();
                    assertThat(body(result).path("realRefundExecutionEnabled").asBoolean()).isFalse();
                    mvc.perform(request(get("/api/v1/platform/billing/subscriptions")).cookie(authenticated.browser().cookie())).andExpect(status().isForbidden());
                } catch(Exception failure){throw new IllegalStateException(failure);}
                finally {tx.setRollbackOnly();}
            });
        } finally {
            fixtureTx.executeWithoutResult(tx->{
                fixtures.queryForObject("SELECT set_config('hich.security.actor_id',?,true)",String.class,account.toString());
                fixtures.update("DELETE FROM platform.platform_account_roles WHERE account_id=? AND role_code=?",account,role);
                fixtures.update("DELETE FROM platform.authorization_role_permissions WHERE role_code=?",role);
                fixtures.update("DELETE FROM platform.authorization_roles WHERE code=?",role);
            });
        }
    }
    @Test void stage06FinancialPermissionsAreNotImplicitInAdministratorRole() throws Exception {
        var authenticated=authenticate();
        mvc.perform(request(get("/api/v1/platform/billing/orders")).cookie(authenticated.browser().cookie()))
            .andExpect(status().isForbidden());
    }
    @Test void trustedEnrollmentDerivesHardwareProperties() {
        var row=runtime.queryForMap("SELECT * FROM platform.eligible_administrator_credentials(?)",account);
        assertThat(row.get("aaguid")).isEqualTo(AAGUID_VALUE);
        assertThat(row.get("hardware_assured")).isEqualTo(true);
        assertThat(row.get("credential_id_digest")).isEqualTo(digest(b64(authenticator.id)));
    }
    @Test void genuineAssertionRotatesSessionAndRejectsOldCookie() throws Exception {
        var started=start();String before=decode(started.browser().cookie());
        var result=verify(started,authenticator.assertion(started.options(),true,"https://"+RP,RP)).andExpect(status().isOk()).andReturn();
        Browser authenticated=new Browser(cookie(result),started.browser().csrf());
        assertThat(decode(authenticated.cookie())).isNotEqualTo(before);
        assertThat(sessions.findById(before)).isNull();
        mvc.perform(request(get("/api/v1/platform/registration-policy")).cookie(started.browser().cookie())).andExpect(status().isUnauthorized());
        mvc.perform(request(get("/api/v1/platform/registration-policy")).cookie(authenticated.cookie())).andExpect(status().isOk());
    }
    @Test void invalidSignatureConsumesChallengeAndCreatesNoSession() throws Exception {
        var started=start();
        verify(started,authenticator.assertion(started.options(),false,"https://"+RP,RP)).andExpect(status().isUnauthorized());
        assertThat(fixtures.queryForObject("SELECT consumed_at IS NOT NULL FROM platform.platform_admin_login_challenges WHERE id=?",Boolean.class,started.id())).isTrue();
        verify(started,authenticator.assertion(started.options(),true,"https://"+RP,RP)).andExpect(status().isUnauthorized());
        assertThat(fixtures.queryForObject("SELECT count(*) FROM platform.platform_administrator_sessions WHERE id=?",Integer.class,started.id())).isZero();
    }
    @Test void wrongOriginRejected() throws Exception {rejectAssertion("https://evil.example",RP);}
    @Test void wrongRpRejected() throws Exception {rejectAssertion("https://"+RP,"evil.example");}
    @Test void successfulChallengeCannotReplay() throws Exception {
        var started=start();String assertion=authenticator.assertion(started.options(),true,"https://"+RP,RP);
        verify(started,assertion).andExpect(status().isOk());
        call("/auth/login/verify",csrf(null),Map.of("challengeId",started.id(),"assertion",assertion)).andExpect(status().isUnauthorized());
        assertThat(fixtures.queryForObject("SELECT consumed_at IS NOT NULL FROM platform.platform_admin_login_challenges WHERE id=?",Boolean.class,started.id())).isTrue();
    }
    @Test void concurrentConsumptionHasExactlyOneWinner() throws Exception {
        var started=start();String assertion=authenticator.assertion(started.options(),true,"https://"+RP,RP);
        String originalId=decode(started.browser().cookie());
        Session stale=sessions.findById(originalId);
        assertThat(stale).isNotNull();
        var gate=new CountDownLatch(1);
        concurrentSessionLoadGate.barrier=new CyclicBarrier(2);
        MvcResult winner;
        try(var workers=Executors.newFixedThreadPool(2)) {
            var a=workers.submit(()->{gate.await();return verify(started,assertion).andReturn();});
            var b=workers.submit(()->{gate.await();return verify(started,assertion).andReturn();});
            gate.countDown();
            var results=List.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS));
            assertThat(results.stream().map(r->r.getResponse().getStatus()).toList()).containsExactlyInAnyOrder(200,401);
            winner=results.stream().filter(r->r.getResponse().getStatus()==200).findFirst().orElseThrow();
            var loser=results.stream().filter(r->r.getResponse().getStatus()==401).findFirst().orElseThrow();
            assertThat(loser.getResponse().getHeaders("Set-Cookie")).noneMatch(h->h.startsWith("__Host-HICHSESSION="));
        } finally {concurrentSessionLoadGate.barrier=null;}
        Cookie authenticated=cookie(winner);
        String rotatedId=decode(authenticated);
        assertThat(rotatedId).isNotEqualTo(originalId);
        assertThat(sessions.findById(originalId)).isNull();
        assertThat(fixtures.queryForObject("SELECT count(*) FROM platform.platform_administrator_sessions WHERE id=?",Integer.class,started.id())).isEqualTo(1);
        mvc.perform(request(get("/api/v1/platform/registration-policy")).cookie(authenticated)).andExpect(status().isOk());

        // Deterministic stale-snapshot interleavings: neither immediate deltas nor a late commit
        // may recreate a key retired by rotation or deletion, or corrupt the winner's hash.
        stale.setAttribute("late-request","must-not-reappear");
        stale.setLastAccessedTime(Instant.now());
        saveSnapshot(stale);
        assertThat(sessions.findById(originalId)).isNull();
        assertThat(sessions.findById(rotatedId).getAttributeNames()).doesNotContain("late-request");
        Session deleted=sessions.findById(rotatedId);
        sessions.deleteById(rotatedId);
        deleted.setAttribute("late-request","must-not-reappear");
        saveSnapshot(deleted);
        assertThat(sessions.findById(rotatedId)).isNull();
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    private void saveSnapshot(Session snapshot) {((SessionRepository)sessions).save(snapshot);}
    @Test void cryptographicStepUpRequiredAndBooleanClaimRejected() throws Exception {
        var auth=authenticate();var step=step(auth.browser());
        call("/step-up/"+step.id()+"/verify",auth.browser(),Map.of("verified",true)).andExpect(status().isBadRequest());
        call("/step-up/"+step.id()+"/verify",auth.browser(),Map.of("assertion",authenticator.assertion(step.options(),true,"https://"+RP,RP))).andExpect(status().isNoContent());
        assertThat(fixtures.queryForObject("SELECT verified_at IS NOT NULL FROM platform.platform_step_up_authorizations WHERE id=?",Boolean.class,step.id())).isTrue();
        call("/step-up/"+step.id()+"/verify",auth.browser(),Map.of("assertion",authenticator.assertion(step.options(),true,"https://"+RP,RP))).andExpect(status().isUnauthorized());
    }
    @Test void cataloguePublicationRequiresVerifiedOperationBoundStepUp() throws Exception {
        try {
            var fixture=prepareCataloguePublicationFixture();
            var auth=authenticate();
            publishCatalogueVersion(auth.browser(),fixture.versionId(),UUID.randomUUID())
                .andExpect(status().isForbidden())
                .andExpect(content().json("{\"code\":\"PLATFORM_STEP_UP_REQUIRED\"}"));

            UUID wrongOperation=verifiedCatalogueStep(auth.browser(),"RETIRE",fixture.versionId());
            publishCatalogueVersion(auth.browser(),fixture.versionId(),wrongOperation)
                .andExpect(status().isForbidden())
                .andExpect(content().json("{\"code\":\"PLATFORM_STEP_UP_REQUIRED\"}"));
            assertThat(fixtures.queryForObject("""
                SELECT consumed_at IS NULL FROM platform.platform_step_up_authorizations WHERE id=?
                """,Boolean.class,wrongOperation)).isTrue();

            UUID publicationStep=verifiedCatalogueStep(auth.browser(),"PUBLISH",fixture.versionId());
            publishCatalogueVersion(auth.browser(),fixture.versionId(),publicationStep)
                .andExpect(status().isOk());

            assertThat(fixtures.queryForObject("""
                SELECT state='PUBLISHED' AND published_at IS NOT NULL
                FROM platform.catalog_plan_versions WHERE id=?
                """,Boolean.class,fixture.versionId())).isTrue();
            assertThat(fixtures.queryForObject("""
                SELECT consumed_at IS NOT NULL FROM platform.platform_step_up_authorizations WHERE id=?
                """,Boolean.class,publicationStep)).isTrue();
            assertThat(fixtures.queryForObject("""
                SELECT count(*) FROM platform.catalog_operation_audit_details d
                JOIN platform.security_audit_events e ON e.id=d.audit_event_id
                WHERE d.entity_type='PLAN_VERSION' AND d.entity_id=? AND d.operation='PUBLISH'
                  AND d.request_digest=? AND e.actor_id=? AND e.action='CATALOG_PLAN_PUBLISHED'
                """,Long.class,fixture.versionId(),
                digest("operation=PUBLISH&versionId="+fixture.versionId()),account)).isEqualTo(1L);
        } finally {
            cleanupCataloguePublicationFixture();
        }
    }
    @Test void failedStepUpCannotReplay() throws Exception {
        var auth=authenticate();var step=step(auth.browser());
        call("/step-up/"+step.id()+"/verify",auth.browser(),Map.of("assertion",authenticator.assertion(step.options(),false,"https://"+RP,RP))).andExpect(status().isUnauthorized());
        call("/step-up/"+step.id()+"/verify",auth.browser(),Map.of("assertion",authenticator.assertion(step.options(),true,"https://"+RP,RP))).andExpect(status().isUnauthorized());
    }
    @Test void revokedCredentialCannotFinishExistingChallenge() throws Exception {
        var started=start();
        fixtures.update("UPDATE platform.platform_admin_credentials SET status='REVOKED' WHERE account_id=?",account);
        try {verify(started,authenticator.assertion(started.options(),true,"https://"+RP,RP)).andExpect(status().isUnauthorized());}
        finally {fixtures.update("UPDATE platform.platform_admin_credentials SET status='ACTIVE' WHERE account_id=?",account);}
    }
    @Test void untrustedSelfAttestationRejected() throws Exception {
        var invitation=invite();Browser browser=csrf(null);
        var result=call("/administrators/invitations/accept/options",browser,Map.of("invitationId",invitation.id(),"token",invitation.token(),"email",invitation.email())).andExpect(status().isOk()).andReturn();
        var challenge=body(result);
        call("/administrators/invitations/accept",browser,Map.of("challengeId",challenge.required("id").asText(),"email",invitation.email(),"password",PASSWORD,
            "token",invitation.token(),"attestation",authenticator.registration(challenge.required("options").asText(),false))).andExpect(status().isUnauthorized());
        call("/administrators/invitations/accept",browser,Map.of("challengeId",challenge.required("id").asText(),"email",invitation.email(),"password",PASSWORD,
            "token",invitation.token(),"attestation",authenticator.registration(challenge.required("options").asText(),true))).andExpect(status().isUnauthorized());
    }
    @Test void runtimeCannotCallObsoleteVerificationOrRawEnrollment() {
        for(String signature:List.of("platform.verify_platform_step_up(uuid,uuid,uuid,text,text,boolean)",
            "platform.complete_first_administrator_bootstrap(text,uuid,text,text,text,bytea,bytea,text,text,uuid,uuid)",
            "platform.accept_administrator_invitation(uuid,text,uuid,text,text,bytea,bytea,text,text,uuid,uuid)",
            "platform.create_platform_administrator_session(uuid,uuid,text,text,text,text,uuid)",
            "platform.initiate_first_administrator_bootstrap(uuid,text,timestamptz,uuid)",
            "platform.finish_administrator_enrollment(uuid,text,text,text,text,text,bytea,bytea,text,text,uuid,bigint,uuid)"))
            assertThat(runtime.queryForObject("SELECT has_function_privilege(current_user,?,'EXECUTE')",Boolean.class,signature)).isFalse();
    }
    @Test void supportMutationRequiresAuthenticatedPlatformSession() throws Exception {
        var browser=csrf(null);
        call("/support/tickets/"+UUID.randomUUID()+"/status",browser,Map.of("status","CLOSED","expectedVersion",1,"stepUpId",UUID.randomUUID())).andExpect(status().isUnauthorized());
    }
    @Test void logoutRevokesDatabaseAndRedisSession() throws Exception {
        var auth=authenticate();
        mvc.perform(request(post("/api/v1/auth/logout")).cookie(auth.browser().cookie()).header("X-CSRF-TOKEN",auth.browser().csrf())).andExpect(status().isNoContent());
        assertThat(fixtures.queryForObject("SELECT revoked_at IS NOT NULL FROM platform.platform_administrator_sessions WHERE id=?",Boolean.class,auth.session())).isTrue();
        assertThat(sessions.findById(decode(auth.browser().cookie()))).isNull();
    }
    @Test void expiredChallengeCannotAuthenticate() throws Exception {
        var started=start();
        fixtures.update("UPDATE platform.platform_admin_login_challenges SET created_at=clock_timestamp()-interval '5 minutes',expires_at=clock_timestamp()-interval '1 minute' WHERE id=?",started.id());
        verify(started,authenticator.assertion(started.options(),true,"https://"+RP,RP)).andExpect(status().isUnauthorized());
    }
    @Test void eitherOfTwoQualifyingAuthenticatorsCanLogin() throws Exception {
        var second=new SyntheticAdministratorAuthenticator();
        byte[] publicKey=new ObjectConverter().getCborConverter().writeValueAsBytes(
            com.webauthn4j.data.attestation.authenticator.EC2COSEKey.create((java.security.interfaces.ECPublicKey)second.key.getPublic(),com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier.ES256));
        UUID credential=UUID.randomUUID();
        var registration=json.readTree(second.registration(json.writeValueAsString(Map.of("challenge",b64(java.security.SecureRandom.getSeed(32)))),true)).required("response");
        // Credential fixture only: both positive sessions still use real HTTP signatures and PostgreSQL finalization.
        fixtures.update("""
            INSERT INTO platform.platform_admin_credentials(id,account_id,credential_id_digest,credential_id,public_key_cose,
                attestation_evidence_digest,attestation_format,aaguid,uv_verified,hardware_assured,attestation_object,attestation_client_data_json)
            VALUES(?,?,?,?,?,?,'packed',?,true,true,?,?)
            """,credential,account,digest(b64(second.id)),second.id,publicKey,digest("second synthetic attestation"),AAGUID_VALUE,
            Base64.getUrlDecoder().decode(registration.required("attestationObject").asText()),Base64.getUrlDecoder().decode(registration.required("clientDataJSON").asText()));
        try {
            var first=start();assertThat(json.readTree(first.options()).required("allowCredentials").size()).isEqualTo(2);
            verify(first,authenticator.assertion(first.options(),true,"https://"+RP,RP)).andExpect(status().isOk());
            var next=start();verify(next,second.assertion(next.options(),true,"https://"+RP,RP)).andExpect(status().isOk());
        } finally {
            fixtures.update("DELETE FROM platform.platform_administrator_sessions WHERE account_id=? AND credential_id_digest=?",account,digest(b64(second.id)));
            fixtures.update("DELETE FROM platform.platform_admin_credentials WHERE id=?",credential);
        }
    }
    @Test void concurrentCredentialUpdatesCannotAcceptTheSamePositiveCounter() throws Exception {
        var first=start();var second=start();long count=authenticator.counter.incrementAndGet();
        String firstReply=authenticator.assertion(first.options(),true,"https://"+RP,RP,count);
        String secondReply=authenticator.assertion(second.options(),true,"https://"+RP,RP,count);
        var gate=new CountDownLatch(1);
        try(var workers=Executors.newFixedThreadPool(2)) {
            var a=workers.submit(()->{gate.await();return verify(first,firstReply).andReturn().getResponse().getStatus();});
            var b=workers.submit(()->{gate.await();return verify(second,secondReply).andReturn().getResponse().getStatus();});
            gate.countDown();assertThat(List.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,401);
        }
        assertThat(fixtures.queryForObject("SELECT signature_count FROM platform.platform_admin_credentials WHERE account_id=?",Long.class,account)).isEqualTo(count);
    }
    @Test void signatureCounterCannotRegress() throws Exception {
        authenticate();long persisted=fixtures.queryForObject("SELECT signature_count FROM platform.platform_admin_credentials WHERE account_id=?",Long.class,account);
        var started=start();verify(started,authenticator.assertion(started.options(),true,"https://"+RP,RP,persisted)).andExpect(status().isUnauthorized());
        assertThat(fixtures.queryForObject("SELECT signature_count FROM platform.platform_admin_credentials WHERE account_id=?",Long.class,account)).isEqualTo(persisted);
    }
    @Test void authenticatorWithoutCountersCanLoginRepeatedly() throws Exception {
        long old=fixtures.queryForObject("SELECT signature_count FROM platform.platform_admin_credentials WHERE account_id=?",Long.class,account);
        fixtures.update("UPDATE platform.platform_admin_credentials SET signature_count=0 WHERE account_id=?",account);
        try {
            for(int i=0;i<2;i++) {
                var started=start();verify(started,authenticator.assertion(started.options(),true,"https://"+RP,RP,0)).andExpect(status().isOk());
                assertThat(fixtures.queryForObject("SELECT signature_count FROM platform.platform_admin_credentials WHERE account_id=?",Long.class,account)).isZero();
            }
        } finally {fixtures.update("UPDATE platform.platform_admin_credentials SET signature_count=? WHERE account_id=?",old,account);}
    }
    @Test void stepUpIsBoundToTheAdministratorSession() throws Exception {
        var first=authenticate();var step=step(first.browser());var other=authenticate();
        call("/step-up/"+step.id()+"/verify",other.browser(),Map.of("assertion",authenticator.assertion(step.options(),true,"https://"+RP,RP))).andExpect(status().isUnauthorized());
        assertThat(fixtures.queryForObject("SELECT verified_at IS NULL FROM platform.platform_step_up_authorizations WHERE id=?",Boolean.class,step.id())).isTrue();
    }
    @Test void revokedCredentialInvalidatesRestoredSession() throws Exception {
        var auth=authenticate();fixtures.update("UPDATE platform.platform_admin_credentials SET status='REVOKED' WHERE account_id=?",account);
        try {mvc.perform(request(get("/api/v1/platform/registration-policy")).cookie(auth.browser().cookie())).andExpect(status().isUnauthorized());}
        finally {fixtures.update("UPDATE platform.platform_admin_credentials SET status='ACTIVE' WHERE account_id=?",account);}
    }
    private record Invitation(UUID id,String email,String token) {}
    private Invitation invite() throws Exception {
        String invitedEmail="invited-"+UUID.randomUUID()+"@example.test";
        String token=b64(java.security.SecureRandom.getSeed(32));
        var auth=authenticate();
        var result=call("/administrators/invitations",auth.browser(),Map.of("email",invitedEmail,"role","PLATFORM_ADMIN","token",token,
            "idempotencyKey",UUID.randomUUID().toString(),"expiresAt",Instant.now().plusSeconds(600).toString())).andExpect(status().isAccepted()).andReturn();
        return new Invitation(UUID.fromString(body(result).required("invitationId").asText()),invitedEmail,token);
    }
    @Test void invitationEnrollmentVerifiesAttestationAndLogin() throws Exception {
        var invitation=invite();var device=new SyntheticAdministratorAuthenticator();
        var auth=enrollInvitation(invitation,device);
        assertThat(fixtures.queryForObject("SELECT status FROM platform.platform_admin_invitations WHERE id=?",String.class,invitation.id())).isEqualTo("ACCEPTED");
        assertThat(fixtures.queryForObject("SELECT account_id FROM platform.platform_administrator_sessions WHERE id=?",UUID.class,auth.session())).isIn(invitedAccounts);
    }
    private Authenticated enrollInvitation(Invitation invitation,SyntheticAdministratorAuthenticator device) throws Exception {
        var browser=csrf(null);
        var options=body(call("/administrators/invitations/accept/options",browser,Map.of("invitationId",invitation.id(),"token",invitation.token(),"email",invitation.email())).andExpect(status().isOk()).andReturn());
        call("/administrators/invitations/accept",browser,Map.of("challengeId",options.required("id").asText(),"email",invitation.email(),"password",PASSWORD,"token",invitation.token(),
            "attestation",device.registration(options.required("options").asText(),true))).andExpect(status().isOk());
        invitedAccounts.add(fixtures.queryForObject("SELECT id FROM platform.accounts WHERE normalized_email=?",UUID.class,invitation.email()));
        browser=csrf(null);
        var challenge=body(call("/auth/login",browser,Map.of("email",invitation.email(),"password",PASSWORD)).andExpect(status().isOk()).andReturn());
        var result=call("/auth/login/verify",browser,Map.of("challengeId",challenge.required("id").asText(),"assertion",device.assertion(challenge.required("options").asText(),true,"https://"+RP,RP))).andExpect(status().isOk()).andReturn();
        return new Authenticated(new Browser(cookie(result),browser.csrf()),UUID.fromString(body(result).required("sessionId").asText()));
    }
    @Test void registrationPolicyRequiresIndependentApprovalAndFreshOperationBoundAssertions() throws Exception {
        var requester=authenticate();var invitation=invite();var approverDevice=new SyntheticAdministratorAuthenticator();
        var approver=enrollInvitation(invitation,approverDevice);
        UUID approverAccount=fixtures.queryForObject("SELECT account_id FROM platform.platform_administrator_sessions WHERE id=?",UUID.class,approver.session());
        // Trusted test operator assigns the independent approver role; no runtime role bypass is used.
        new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(fixtures.getDataSource())).execute(status->{
            fixtures.queryForObject("SELECT set_config('hich.security.actor_id',?,true)",String.class,account.toString());
            fixtures.update("INSERT INTO platform.platform_account_roles(account_id,role_code,active,grant_version,granted_by) VALUES(?,'PLATFORM_SUPER_ADMIN',true,1,?)",approverAccount,account);
            return null;
        });
        var current=fixtures.queryForMap("SELECT version,manual_approval_required FROM platform.registration_policy WHERE singleton");
        long version=((Number)current.get("version")).longValue();boolean old=(Boolean)current.get("manual_approval_required");
        Map<String,String> parameters=Map.of("expectedVersion",Long.toString(version),"old",Boolean.toString(old),"requested",Boolean.toString(!old));
        UUID requestStep=verifiedPolicyStep(requester.browser(),authenticator,parameters);
        var approval=body(call("/registration-policy/changes",requester.browser(),Map.of("expectedVersion",version,"manualApprovalRequired",!old,"stepUpId",requestStep,"idempotencyDigest",digest(UUID.randomUUID().toString()))).andExpect(status().isOk()).andReturn());
        UUID approvalId=UUID.fromString(approval.required("approvalId").asText());
        UUID selfStep=verifiedPolicyStep(requester.browser(),authenticator,parameters);
        call("/registration-policy/changes/"+approvalId+"/approve",requester.browser(),Map.of("stepUpId",selfStep)).andExpect(status().isUnauthorized());
        UUID wrongStep=verifiedPolicyStep(approver.browser(),approverDevice,Map.of("expectedVersion",Long.toString(version),"old",Boolean.toString(old),"requested",Boolean.toString(old)));
        call("/registration-policy/changes/"+approvalId+"/approve",approver.browser(),Map.of("stepUpId",wrongStep)).andExpect(status().isUnauthorized());
        UUID approveStep=verifiedPolicyStep(approver.browser(),approverDevice,parameters);
        call("/registration-policy/changes/"+approvalId+"/approve",approver.browser(),Map.of("stepUpId",approveStep)).andExpect(status().isOk());
        UUID applyStep=verifiedPolicyStep(requester.browser(),authenticator,parameters);
        // Exercise the actual HTTP mutation in a rollback-only test transaction to preserve append-only policy history.
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status->{
            try {
                mvc.perform(request(put("/api/v1/platform/registration-policy")).cookie(requester.browser().cookie()).header("X-CSRF-TOKEN",requester.browser().csrf()).contentType("application/json")
                    .content(json.writeValueAsString(Map.of("manualApprovalRequired",!old,"expectedVersion",version,"stepUpId",applyStep,"approvalId",approvalId,"idempotencyKey",UUID.randomUUID().toString())))).andExpect(status().isOk());
                assertThat(runtime.queryForObject("SELECT manual_approval_required FROM platform.customer_registration_policy(?,?,?,?)",Boolean.class,
                    requester.session(),account,fixtures.queryForObject("SELECT session_binding_digest FROM platform.platform_administrator_sessions WHERE id=?",String.class,requester.session()),RP)).isEqualTo(!old);
                status.setRollbackOnly();return null;
            } catch(Exception failure) {throw new IllegalStateException(failure);}
        });
        assertThat(fixtures.queryForObject("SELECT version FROM platform.registration_policy WHERE singleton",Long.class)).isEqualTo(version);
    }
    private UUID verifiedPolicyStep(Browser browser,SyntheticAdministratorAuthenticator device,Map<String,String> parameters) throws Exception {
        var result=body(call("/step-up",browser,Map.of("permission","platform.registration.policy.manage","targetType","RESOURCE","targetId","REGISTRATION_POLICY","parameters",parameters)).andExpect(status().isOk()).andReturn());
        UUID id=UUID.fromString(result.required("id").asText());
        call("/step-up/"+id+"/verify",browser,Map.of("assertion",device.assertion(result.required("options").asText(),true,"https://"+RP,RP))).andExpect(status().isNoContent());
        return id;
    }
    private UUID verifiedCatalogueStep(Browser browser,String operation,UUID versionId) throws Exception {
        Map<String,String> parameters=Map.of("operation",operation,"versionId",versionId.toString());
        var result=body(call("/step-up",browser,Map.of("permission","platform.catalog.publish",
            "targetType","RESOURCE","targetId",versionId.toString(),"parameters",parameters))
            .andExpect(status().isOk()).andReturn());
        UUID id=UUID.fromString(result.required("id").asText());
        call("/step-up/"+id+"/verify",browser,Map.of("assertion",
            authenticator.assertion(result.required("options").asText(),true,"https://"+RP,RP)))
            .andExpect(status().isNoContent());
        return id;
    }
    private ResultActions publishCatalogueVersion(Browser browser,UUID versionId,UUID stepUpId) throws Exception {
        return call("/catalog/plans/versions/"+versionId+"/publish",browser,Map.of("stepUpId",stepUpId));
    }
    private record CatalogueFixture(UUID versionId,UUID familyId,UUID productId,String supportTierCode) {}
    private CatalogueFixture prepareCataloguePublicationFixture() throws Exception {
        catalogueFixtureLock=fixtures.getDataSource().getConnection();
        try(var statement=catalogueFixtureLock.createStatement();
            var result=statement.executeQuery("SELECT pg_catalog.pg_advisory_lock("
                +CATALOGUE_FIXTURE_LOCK+"::bigint)")) {
            result.next();
        }
        UUID productId=fixtures.queryForObject(
            "SELECT id FROM platform.catalog_products WHERE code='mobile_shop'",UUID.class);
        UUID familyId=fixtures.queryForObject("""
            SELECT id FROM platform.catalog_plan_families WHERE product_id=? AND code='plus'
            """,UUID.class,productId);
        cleanupAbandonedCataloguePublicationFixtures(productId,familyId);
        assertThat(fixtures.queryForObject("""
            SELECT provisioning_supported FROM platform.catalog_products WHERE id=?
            """,Boolean.class,productId)).isFalse();
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.catalog_plan_versions
            WHERE plan_family_id=? AND state='PUBLISHED'
            """,Long.class,familyId)).isZero();

        String supportTierCode="s2pub."+RUN.replace("-","");
        String fixtureDigest=CATALOGUE_FIXTURE_DIGEST_PREFIX
            +UUID.randomUUID().toString().replace("-","")+"0".repeat(24);
        UUID versionId=UUID.randomUUID();
        int nextVersion=fixtures.queryForObject("""
            SELECT COALESCE(max(version_number),0)+1
            FROM platform.catalog_plan_versions WHERE plan_family_id=?
            """,Integer.class,familyId);
        fixtures.update("""
            INSERT INTO platform.catalog_support_tiers(code,display_name,description,enabled)
            VALUES(?, 'Synthetic test tier', 'Stage 02 synthetic publication fixture', true)
            """,supportTierCode);
        fixtures.update("""
            INSERT INTO platform.catalog_plan_versions(
                id,plan_family_id,version_number,state,idempotency_digest,price_minor_units,
                currency_code,billing_period_days,employee_unlimited,storage_unlimited,support_tier_code,
                created_by)
            VALUES(?,?,?,'DRAFT',?,12345,'LKR',30,true,true,?,?)
            """,versionId,familyId,nextVersion,fixtureDigest,supportTierCode,account);
        setCatalogueProvisioning(productId,true);
        catalogueProvisioningChanged=true;
        return new CatalogueFixture(versionId,familyId,productId,supportTierCode);
    }
    private void cleanupAbandonedCataloguePublicationFixtures(UUID productId,UUID familyId) {
        var stale=fixtures.query("""
            SELECT id FROM platform.catalog_plan_versions
            WHERE plan_family_id=? AND idempotency_digest LIKE ?
            """,(row,index)->row.getObject(1,UUID.class),familyId,CATALOGUE_FIXTURE_DIGEST_PREFIX+"%");
        boolean provisionable=fixtures.queryForObject("""
            SELECT provisioning_supported FROM platform.catalog_products WHERE id=?
            """,Boolean.class,productId);
        if(provisionable&&stale.isEmpty()) {
            throw new IllegalStateException("Catalogue product has unexpected provisioning state");
        }
        if(!stale.isEmpty()) {
            removeCataloguePublicationVersions(familyId);
            fixtures.update("""
                DELETE FROM platform.catalog_support_tiers
                WHERE description='Stage 02 synthetic publication fixture'
                  AND code LIKE 's2pub.%'
                """);
            setCatalogueProvisioning(productId,false);
        }
    }
    private void cleanupCataloguePublicationFixture() {
        if(fixtures==null||catalogueFixtureLock==null)return;
        try {
            UUID productId=fixtures.queryForObject(
                "SELECT id FROM platform.catalog_products WHERE code='mobile_shop'",UUID.class);
            UUID familyId=fixtures.queryForObject("""
                SELECT id FROM platform.catalog_plan_families WHERE product_id=? AND code='plus'
                """,UUID.class,productId);
            removeCataloguePublicationVersions(familyId);
            fixtures.update("""
                DELETE FROM platform.catalog_support_tiers
                WHERE description='Stage 02 synthetic publication fixture'
                  AND code LIKE 's2pub.%'
                """);
            if(catalogueProvisioningChanged) {
                setCatalogueProvisioning(productId,false);
                catalogueProvisioningChanged=false;
            }
        } finally {
            try {
                catalogueFixtureLock.close();
                catalogueFixtureLock=null;
            } catch(java.sql.SQLException failure) {
                throw new IllegalStateException("Unable to release catalogue fixture lock",failure);
            }
        }
    }
    private void removeCataloguePublicationVersions(UUID familyId) {
        new org.springframework.transaction.support.TransactionTemplate(
            new org.springframework.jdbc.datasource.DataSourceTransactionManager(fixtures.getDataSource()))
            .executeWithoutResult(status->{
                fixtures.execute("ALTER TABLE platform.catalog_plan_versions "
                    +"DISABLE TRIGGER catalog_plan_versions_immutable");
                fixtures.execute("ALTER TABLE platform.catalog_plan_features "
                    +"DISABLE TRIGGER catalog_plan_features_controlled_mutation");
                try {
                    fixtures.update("""
                        DELETE FROM platform.catalog_plan_features
                        WHERE plan_version_id IN (
                            SELECT id FROM platform.catalog_plan_versions
                            WHERE plan_family_id=? AND idempotency_digest LIKE ?)
                        """,familyId,CATALOGUE_FIXTURE_DIGEST_PREFIX+"%");
                    fixtures.update("""
                        DELETE FROM platform.catalog_plan_versions
                        WHERE plan_family_id=? AND idempotency_digest LIKE ?
                        """,familyId,CATALOGUE_FIXTURE_DIGEST_PREFIX+"%");
                } finally {
                    fixtures.execute("ALTER TABLE platform.catalog_plan_features "
                        +"ENABLE TRIGGER catalog_plan_features_controlled_mutation");
                    fixtures.execute("ALTER TABLE platform.catalog_plan_versions "
                        +"ENABLE TRIGGER catalog_plan_versions_immutable");
                }
            });
    }
    private void setCatalogueProvisioning(UUID productId,boolean supported) {
        new org.springframework.transaction.support.TransactionTemplate(
            new org.springframework.jdbc.datasource.DataSourceTransactionManager(fixtures.getDataSource()))
            .executeWithoutResult(status->{
                fixtures.execute("ALTER TABLE platform.catalog_products "
                    +"DISABLE TRIGGER catalog_products_controlled_mutation");
                try {
                    assertThat(fixtures.update("""
                        UPDATE platform.catalog_products SET provisioning_supported=? WHERE id=?
                        """,supported,productId)).isEqualTo(1);
                } finally {
                    fixtures.execute("ALTER TABLE platform.catalog_products "
                        +"ENABLE TRIGGER catalog_products_controlled_mutation");
                }
            });
    }
    private void rejectAssertion(String origin,String rp) throws Exception {
        var started=start();verify(started,authenticator.assertion(started.options(),true,origin,rp)).andExpect(status().isUnauthorized());
    }
    private Authenticated authenticate() throws Exception {
        var started=start();var result=verify(started,authenticator.assertion(started.options(),true,"https://"+RP,RP)).andExpect(status().isOk()).andReturn();
        return new Authenticated(new Browser(cookie(result),started.browser().csrf()),UUID.fromString(body(result).required("sessionId").asText()));
    }
    private Started start() throws Exception {
        Browser browser=csrf(null);var result=call("/auth/login",browser,Map.of("email",email,"password",PASSWORD)).andExpect(status().isOk()).andReturn();
        return new Started(browser,UUID.fromString(body(result).required("id").asText()),body(result).required("options").asText());
    }
    private Started step(Browser browser) throws Exception {
        var result=call("/step-up",browser,Map.of("permission","platform.registration.policy.manage","targetType","RESOURCE","targetId","REGISTRATION_POLICY",
            "parameters",Map.of("expectedVersion","1","old","false","requested","true"))).andExpect(status().isOk()).andReturn();
        return new Started(browser,UUID.fromString(body(result).required("id").asText()),body(result).required("options").asText());
    }
    private ResultActions verify(Started started,String assertion) throws Exception {return call("/auth/login/verify",started.browser(),Map.of("challengeId",started.id(),"assertion",assertion));}
    private ResultActions call(String path,Browser browser,Object body) throws Exception {
        return mvc.perform(request(post("/api/v1/platform"+path)).cookie(browser.cookie()).header("X-CSRF-TOKEN",browser.csrf()).contentType("application/json").content(json.writeValueAsString(body)))
            .andDo(result->{
                if(path.endsWith("/options")&&result.getResponse().getStatus()==200)
                    ceremonyIds.add(UUID.fromString(body(result).required("id").asText()));
                for(String header:result.getResponse().getHeaders("Set-Cookie"))
                    if(header.startsWith("__Host-HICHSESSION=")&&!header.startsWith("__Host-HICHSESSION=;"))cookie(result);
            });
    }
    private Browser csrf(Cookie previous) throws Exception {
        var request=request(get("/api/v1/auth/csrf"));if(previous!=null)request.cookie(previous);
        var result=mvc.perform(request).andExpect(status().isOk()).andReturn();
        return new Browser(previous==null?cookie(result):previous,body(result).required("token").asText());
    }
    private MockHttpServletRequestBuilder request(MockHttpServletRequestBuilder b) {
        return b.secure(true).header("Host",RP).header("Origin","https://"+RP).with(r->{r.setServerName(RP);r.setRemoteAddr("admin-test-"+RUN);r.setServletPath(r.getRequestURI());return r;});
    }
    private JsonNode body(MvcResult r) throws Exception {return json.readTree(r.getResponse().getContentAsString());}
    private Cookie cookie(MvcResult result) {
        String value=result.getResponse().getHeaders("Set-Cookie").stream().filter(s->s.startsWith("__Host-HICHSESSION=")).findFirst().orElseThrow().split(";",2)[0].substring("__Host-HICHSESSION=".length());
        var cookie=new Cookie("__Host-HICHSESSION",value);sessionIds.add(decode(cookie));return cookie;
    }
    private static String decode(Cookie cookie) {return new String(Base64.getDecoder().decode(cookie.getValue()),StandardCharsets.UTF_8);}
    private static String digest(String s) {
        try{return HexFormat.of().formatHex(hash(s.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}
    }
}
