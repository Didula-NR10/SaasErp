package com.saaserp.erp.platform.identity;

import com.saaserp.erp.platform.identity.application.IdentityRepository;
import com.saaserp.erp.platform.identity.application.ProtectionSessionState;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.billing.application.PaymentEventService;
import com.saaserp.erp.platform.billing.application.PaymentEventRepository;
import com.saaserp.erp.platform.billing.application.PaymentEventWorker;
import com.saaserp.erp.platform.billing.application.BillingPaymentService;
import com.saaserp.erp.platform.billing.application.BillingPaymentRepository;
import com.saaserp.erp.platform.billing.application.PaymentGateway;
import com.saaserp.erp.platform.authorization.application.AuthorizationService;
import com.saaserp.erp.platform.billing.infrastructure.HmacPaymentEventAuthenticator;
import com.saaserp.erp.platform.billing.infrastructure.PaymentEventTestSigner;
import com.saaserp.erp.platform.billing.infrastructure.SimulatorPaymentGateway;
import com.saaserp.erp.shared.tenant.application.TenantContextHolder;
import com.saaserp.erp.ErpApplication;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Owner-run tests: real existing PostgreSQL/Redis, no container creation or administrator login. */
@SpringBootTest(classes = ErpApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthenticationIntegrationTest {
    private static final java.security.SecureRandom TEST_RANDOM = new java.security.SecureRandom();
    private static final String RUN = UUID.randomUUID().toString().replace("-", "");
    private static final String A = "a-" + RUN + ".test";
    private static final String B = "b-" + RUN + ".test";
    private static final String NS = "hich:test:auth:" + RUN;
    private static final String PAYMENT_TEST_KEY = newPaymentTestKey();
    private static final String PAYHERE_TEST_SECRET = newPaymentTestKey();
    private static final String PAYHERE_CALLBACK_HOST = "payhere-"+RUN+".test";
    private static final String PASSWORD = "a long unique integration passphrase";
    private static final long BILLING_CATALOG_FIXTURE_LOCK = 7310042002L;
    private static final String BILLING_FIXTURE_DIGEST_PREFIX = "b1111e05";
    private static final String BILLING_FIXTURE_SUPPORT_TIER = "stage02.billing.test";
    private static final String BILLING_FIXTURE_FEATURE = "stage02.billing.snapshot";
    @DynamicPropertySource static void configure(DynamicPropertyRegistry registry) {
        registry.add("app.security.password-blocklist", AuthenticationIntegrationTest::blocklist);
        registry.add("app.security.origins", () -> "https://" + A + ",https://" + B);
        registry.add("app.security.session-namespace", () -> NS);
        registry.add("app.runtime.environment", () -> "test");
        registry.add("app.billing.payhere.enabled",()->"true");
        registry.add("app.billing.payhere.checkout-enabled",()->"true");
        registry.add("app.billing.payhere.mode",()->"SANDBOX");
        registry.add("app.billing.payhere.merchant-id",()->"1000000");
        registry.add("app.billing.payhere.merchant-secret",()->PAYHERE_TEST_SECRET);
        registry.add("app.billing.payhere.notify-url",()->"https://"+PAYHERE_CALLBACK_HOST+com.saaserp.erp.platform.billing.application.HostedPaymentProvider.NOTIFY_PATH);
        registry.add("app.billing.payhere.return-url",()->"https://"+A+"/billing/return");
        registry.add("app.billing.payhere.cancel-url",()->"https://"+A+"/billing/cancel");
        registry.add("app.billing.simulator.enabled", () -> "true");
        registry.add("app.billing.simulator.environment", () -> "TEST");
        registry.add("app.billing.simulator.key-id", () -> "test-" + RUN);
        registry.add("app.billing.simulator.hmac-key", () -> PAYMENT_TEST_KEY);
        registry.add("app.billing.event-poll-interval", () -> "PT1H");
    }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate runtime;
    @Autowired PasswordEncoder encoder;
    @Autowired IdentityRepository identities;
    @Autowired SessionRepository<? extends Session> sessions;
    @Autowired StringRedisTemplate redis;
    @Autowired org.springframework.data.redis.core.RedisTemplate<String,Object> rawSessions;
    @Autowired @org.springframework.beans.factory.annotation.Qualifier("sessionSecurityEpoch") String sessionEpoch;

    @Autowired ObjectMapper json;
    @Autowired SimulatorPaymentGateway simulator;
    @Autowired PaymentEventService paymentEvents;
    @Autowired PaymentEventRepository paymentEventRepository;
    @Autowired PaymentEventWorker paymentEventWorker;
    @Autowired HmacPaymentEventAuthenticator paymentEventAuthenticator;
    @Autowired BillingPaymentService billingPayments;
    @Autowired BillingPaymentRepository billingPaymentRepository;
    @Autowired AuthorizationService authorization;
    @Value("${app.datasource.migration.url}") String url;
    @Value("${app.datasource.migration.username}") String user;
    @Value("${app.datasource.migration.password}") String migrationPassword;
    private JdbcTemplate fixtures;
    private UUID account, companyA, companyB;
    private UUID billingFixtureOrder;
    private final Set<UUID> ownedBillingOrders = new LinkedHashSet<>();
    private final Set<String> ownedPaymentEventIds = new LinkedHashSet<>();
    private UUID billingProductId, billingPlanFamilyId, billingFixturePlanVersion;
    private Boolean originalProductProvisioningSupported;
    private Connection billingCatalogFixtureLock;
    private String rollbackTriggerName, rollbackFunctionName;
    private String email, source;
    private final Set<String> ownedLimiterIdentities = new HashSet<>();
    private final Set<String> ownedSessions = new HashSet<>();
    private final Set<String> mfaLimiterScopes = new HashSet<>();
    private WebAuthnTestAuthenticator ownerAuthenticator;
    private boolean ownerAuthenticatorEnrolled;
    private record BrowserAuthentication(Cookie cookie,String csrf) { }
    private record PaymentFixture(UUID orderId,UUID attemptId,String providerOrderReference) { }

    @BeforeEach void seedUsingRestrictedTestMigrator() {
        assertThat(runtime.queryForObject("SELECT current_database()", String.class)).isEqualTo("hich_erp_test");
        assertThat(runtime.queryForObject("SELECT current_user", String.class)).isEqualTo("hich_runtime_test");
        assertThat(user).isEqualTo("hich_migrator_test");
        fixtures = new JdbcTemplate(new DriverManagerDataSource(url, user, migrationPassword));
        assertThat(fixtures.queryForObject("SELECT current_database()", String.class)).isEqualTo("hich_erp_test");
        account = UUID.randomUUID(); companyA = UUID.randomUUID(); companyB = UUID.randomUUID();
        email = account + "@example.test"; source = "source-" + account; ownedLimiterIdentities.add(email);
        fixtures.update("INSERT INTO platform.accounts(id, normalized_email, password_hash, status, email_verified,email_verified_at) VALUES (?,?,?,'ACTIVE',true,CURRENT_TIMESTAMP)", account,email,encoder.encode(PASSWORD));
        fixtures.update("INSERT INTO platform.auth_companies(id,hostname,status,entitled,mfa_required) VALUES (?,?,'ACTIVE',true,false),(?,?,'ACTIVE',true,false)",companyA,A,companyB,B);
        fixtures.update("INSERT INTO platform.company_memberships(account_id,company_id,membership_status,mfa_required) VALUES (?,?, 'ACTIVE',false),(?,?, 'ACTIVE',false)",account,companyA,account,companyB);
    }
    @AfterEach void deleteOnlyOwnedRowsAndKeys() throws Exception {
        if (TestTransaction.isActive()) {
            TestTransaction.flagForRollback();
            TestTransaction.end();
        }
        try {
            removeBillingRollbackHook();
            cleanupOwnedSubscriptions();
            cleanupOwnedPaymentTransactions();
            cleanupOwnedBillingOrders();
            cleanupBillingCatalogueFixture();
            for (String id : ownedSessions) sessions.deleteById(id);
            if (account != null && fixtures != null) {
                fixtures.update("DELETE FROM platform.authentication_sessions WHERE account_id = ?", account);
                fixtures.update("DELETE FROM platform.mfa_challenges WHERE transaction_id IN (SELECT id FROM platform.mfa_transactions WHERE account_id=?)",account);
                fixtures.update("DELETE FROM platform.mfa_transactions WHERE account_id = ?",account);
                fixtures.update("DELETE FROM platform.webauthn_credentials WHERE account_id = ?",account);
                fixtures.update("DELETE FROM platform.account_totp WHERE account_id = ?",account);
                fixtures.update("DELETE FROM platform.recovery_codes WHERE account_id = ?",account);
                fixtures.update("DELETE FROM platform.security_notifications WHERE account_id = ?",account);
                fixtures.update("DELETE FROM platform.account_tokens WHERE account_id = ?",account);
                fixtures.update("DELETE FROM platform.company_profiles WHERE company_id IN (?,?)",companyA,companyB);
                fixtures.update("DELETE FROM platform.company_memberships WHERE account_id = ?", account);
                fixtures.update("DELETE FROM platform.accounts WHERE id = ?", account);
                fixtures.update("DELETE FROM platform.auth_companies WHERE id IN (?,?)",companyA,companyB);
                for (String value : ownedLimiterIdentities) redis.delete(NS + ":limits:account:" + digest(value));
                for (String scope : mfaLimiterScopes) redis.delete(NS + ":protection:limits:account:" + digest(scope));
                redis.delete(NS + ":protection:limits:source:" + digest(source));
                redis.delete(NS + ":limits:source:" + digest(source));
            }
        } finally {
            try {
                if (billingCatalogFixtureLock != null) {
                    billingCatalogFixtureLock.close();
                    billingCatalogFixtureLock = null;
                }
            } finally {
                assertThat(TenantContextHolder.current()).isEmpty();
            }
        }
    }
    @Test void loginRotatesSessionStoresNoPasswordAndSetsHostCookie() throws Exception {
        var csrf = csrf(A);
        var result = login(A, csrf, PASSWORD).andExpect(status().isNoContent()).andReturn();
        Cookie authenticated = cookie(result);
        assertThat(authenticated.getValue()).isNotEqualTo(csrf.cookie().getValue());
        String set = result.getResponse().getHeader("Set-Cookie");
        assertThat(set).contains("__Host-HICHSESSION=", "Secure", "HttpOnly", "Path=/", "SameSite=Strict").doesNotContain("Domain=");
        String id = decode(authenticated);
        Session stored = sessions.findById(id);
        assertThat(stored).isNotNull();
        var context = (SecurityContextImpl) stored.getAttribute("SPRING_SECURITY_CONTEXT");
        assertThat(context.getAuthentication().getPrincipal()).isInstanceOf(SessionGrant.class);
        assertThat(context.getAuthentication().getCredentials()).isNull();
        mvc.perform(request(get("/api/v1/auth/session"),A).cookie(authenticated)).andExpect(status().isOk())
            .andExpect(jsonPath("$.companyId").value(companyA.toString()));
        mvc.perform(request(get("/api/v1/auth/session"),A).cookie(csrf.cookie())).andExpect(status().isUnauthorized());
    }
    @Test void invalidPasswordReturnsGenericFailureAndNoAuthorizedSession() throws Exception {
        var csrf = csrf(A);
        UUID correlation=UUID.randomUUID();
        mvc.perform(form("/api/v1/auth/login",A).cookie(csrf.cookie()).header("X-CSRF-TOKEN",csrf.token())
            .header("X-Correlation-ID",correlation.toString()).param("email",email).param("password","incorrect"))
            .andExpect(status().isUnauthorized()).andExpect(content().json("{\"code\":\"authentication_failed\"}"))
            .andExpect(header().string("X-Correlation-ID",correlation.toString()));
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.security_audit_events
            WHERE correlation_id=? AND action='LOGIN_DENIED' AND outcome='DENIED'
            """,Long.class,correlation)).isEqualTo(1L);
        mvc.perform(request(get("/api/v1/auth/session"),A).cookie(csrf.cookie())).andExpect(status().isUnauthorized());
    }
    @Test void knownAndUnknownLoginFailuresHaveEquivalentPublicResponsesAndAccountLimits() throws Exception {
        String absent="absent-"+UUID.randomUUID()+"@example.invalid";
        ownedLimiterIdentities.add(absent);
        for(String identity:List.of(email,absent)) {
            var csrf=csrf(A);
            for(int attempt=0;attempt<10;attempt++) {
                mvc.perform(form("/api/v1/auth/login",A).cookie(csrf.cookie()).header("X-CSRF-TOKEN",csrf.token())
                    .param("email",identity).param("password","incorrect"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().json("{\"code\":\"authentication_failed\"}"));
            }
            mvc.perform(form("/api/v1/auth/login",A).cookie(csrf.cookie()).header("X-CSRF-TOKEN",csrf.token())
                .param("email",identity).param("password","incorrect"))
                .andExpect(status().isTooManyRequests()).andExpect(content().json("{\"code\":\"too_many_requests\"}"));
            mvc.perform(request(get("/api/v1/auth/session"),A).cookie(csrf.cookie())).andExpect(status().isUnauthorized());
        }
    }
    @Test void apiResponsesSetSecurityHeadersAndAllowOnlyTheExactOrigin() throws Exception {
        UUID correlation=UUID.randomUUID();
        var result=mvc.perform(request(get("/api/v1/auth/csrf"),A)
            .header("Origin","https://"+A).header("X-Correlation-ID",correlation.toString()))
            .andExpect(status().isOk()).andReturn();

        assertThat(result.getResponse().getHeader("Access-Control-Allow-Origin")).isEqualTo("https://"+A);
        assertThat(result.getResponse().getHeader("Access-Control-Allow-Credentials")).isEqualTo("true");
        assertThat(result.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(result.getResponse().getHeader("Content-Security-Policy")).contains("default-src 'none'");
        assertThat(result.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(result.getResponse().getHeader("X-Frame-Options")).isEqualTo("DENY");
        assertThat(result.getResponse().getHeader("Referrer-Policy")).isEqualTo("no-referrer");
        assertThat(result.getResponse().getHeader("Strict-Transport-Security")).contains("max-age=31536000");
        assertThat(result.getResponse().getHeader("X-Correlation-ID")).isEqualTo(correlation.toString());
    }
    @Test void csrfIsRequiredForLoginAndRegistration() throws Exception {
        mvc.perform(form("/api/v1/auth/login",A).param("email",email).param("password",PASSWORD)).andExpect(status().isForbidden());
        mvc.perform(form("/api/v1/auth/register",A).param("email",email).param("password",PASSWORD)).andExpect(status().isForbidden());
    }
    @Test void requestDtosRejectUnknownPrivilegeFields() throws Exception {
        var csrf=csrf(A);
        mvc.perform(request(post("/api/v1/auth/account/email/request"),A).header("Origin","https://"+A).cookie(csrf.cookie())
            .header("X-CSRF-TOKEN",csrf.token()).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
            .content("{\"email\":\"unknown@example.test\",\"role\":\"OWNER\"}"))
            .andExpect(status().isBadRequest());
    }
    @Test void unauthorizedAndUnlistedEndpointsRemainDenied() throws Exception {
        mvc.perform(request(get("/api/v1/auth/session"),A)).andExpect(status().isUnauthorized());
        Cookie cookie = authenticated();
        mvc.perform(request(get("/api/v1/anything"),A).cookie(cookie)).andExpect(status().isForbidden());
    }
    @Test void publicCatalogueListsProductsButNeverUnconfiguredPlansAsPurchasable() throws Exception {
        var productsResponse = mvc.perform(request(get("/api/v1/catalog/products"),A))
            .andExpect(status().isOk()).andReturn();
        var products = json.readTree(productsResponse.getResponse().getContentAsString()).path("items");
        assertThat(products.size()).isEqualTo(4);
        for (var product : products) {
            assertThat(product.path("purchaseAvailable").asBoolean()).isFalse();
        }

        var plansResponse = mvc.perform(request(get("/api/v1/catalog/products/mobile_shop/plans"),A))
            .andExpect(status().isOk()).andReturn();
        var plans = json.readTree(plansResponse.getResponse().getContentAsString());
        assertThat(plans.path("items")).isEmpty();
        assertThat(plans.path("totalElements").asLong()).isZero();
    }
    @Test void publicCatalogueReturnsPublishedPlanFieldsThroughTheHttpEndpoint() throws Exception {
        UUID planVersion = prepareBillingCatalogueFixture(12345, 7);

        var response = mvc.perform(request(get("/api/v1/catalog/products/mobile_shop/plans"),A))
            .andExpect(status().isOk()).andReturn();
        var plans = json.readTree(response.getResponse().getContentAsString());
        assertThat(plans.path("totalElements").asLong()).isEqualTo(1L);
        assertThat(plans.path("items").get(0).path("productCode").asText()).isEqualTo("mobile_shop");
        assertThat(plans.path("items").get(0).path("planCode").asText()).isEqualTo("plus");
        assertThat(plans.path("items").get(0).path("versionId").asText()).isEqualTo(planVersion.toString());
        assertThat(plans.path("items").get(0).path("priceMinorUnits").asLong()).isEqualTo(12345L);
        assertThat(plans.path("items").get(0).path("currencyCode").asText()).isEqualTo("LKR");
    }
    @Test void stage02OwnerCanPurchaseWhileCompanyHasNoPaidEntitlement() throws Exception {
        fixtures.update("UPDATE platform.auth_companies SET entitled=false WHERE id=?",companyA);
        UUID planVersion = prepareBillingCatalogueFixture(12345, 7);
        BrowserAuthentication authenticated = authenticateOwner();

        var created = createBillingOrder(authenticated, planVersion,
            "unentitled-purchase-" + UUID.randomUUID().toString().replace("-", ""))
            .andExpect(status().isCreated()).andReturn();
        var order = json.readTree(created.getResponse().getContentAsString());
        assertThat(order.path("state").asText()).isEqualTo("PENDING_PAYMENT");
        Session session = sessions.findById(decode(authenticated.cookie()));
        var context = (SecurityContextImpl) session.getAttribute("SPRING_SECURITY_CONTEXT");
        var grant = (SessionGrant) context.getAuthentication().getPrincipal();
        assertThat(runtime.queryForObject("""
            SELECT platform.authorize_company_session(?,?,?,?,?)
            """, Boolean.class, grant.id(), grant.accountId(), grant.companyId(), grant.hostname(),
            "company.billing.purchase")).isTrue();
        assertThat(runtime.queryForObject("""
            SELECT platform.authorize_company_session(?,?,?,?,?)
            """, Boolean.class, grant.id(), grant.accountId(), grant.companyId(), grant.hostname(),
            "company.roles.manage")).isFalse();
    }
    @Test void stage02BillingEmployeeCannotCreateWhilePurchaseTermsAreUnavailable() throws Exception {
        var csrf=csrf(A);
        var login=login(A,csrf,PASSWORD).andExpect(status().isNoContent()).andReturn();
        Cookie authenticated=cookie(login);
        mvc.perform(request(post("/api/v1/billing/orders"),A)
                .cookie(authenticated).header("Origin","https://"+A)
                .header("X-CSRF-TOKEN",csrf.token())
                .header("Idempotency-Key","billing-order-unavailable-key")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"companyId\":\""+companyA+"\",\"planVersionId\":\""+UUID.randomUUID()+"\"}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("access_denied"));
    }
    @Test void stage02BillingRejectsForgedCompanyAndMissingCsrf() throws Exception {
        var csrf=csrf(A);
        var login=login(A,csrf,PASSWORD).andExpect(status().isNoContent()).andReturn();
        Cookie authenticated=cookie(login);
        mvc.perform(request(post("/api/v1/billing/orders"),A)
                .cookie(authenticated).header("Origin","https://"+A)
                .header("X-CSRF-TOKEN",csrf.token())
                .header("Idempotency-Key","billing-forged-company-key")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"companyId\":\""+companyB+"\",\"planVersionId\":\""+UUID.randomUUID()+"\"}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("access_denied"));
        mvc.perform(request(post("/api/v1/billing/orders"),A)
                .cookie(authenticated).header("Origin","https://"+A)
                .header("Idempotency-Key","billing-missing-csrf-key")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"companyId\":\""+companyA+"\",\"planVersionId\":\""+UUID.randomUUID()+"\"}"))
            .andExpect(status().isForbidden());
    }
    @Test void stage02BillingListAndGetRemainObjectBounded() throws Exception {
        var csrf=csrf(A);
        var login=login(A,csrf,PASSWORD).andExpect(status().isNoContent()).andReturn();
        Cookie authenticated=cookie(login);
        mvc.perform(request(get("/api/v1/billing/companies/"+companyA+"/orders"),A)
                .cookie(authenticated).header("Origin","https://"+A))
            .andExpect(status().isForbidden());
        mvc.perform(request(get("/api/v1/billing/orders/"+UUID.randomUUID()),A)
                .cookie(authenticated).header("Origin","https://"+A))
            .andExpect(status().isForbidden());
        mvc.perform(request(get("/api/v1/billing/companies/"+companyB+"/orders"),A)
                .cookie(authenticated).header("Origin","https://"+A))
            .andExpect(status().isForbidden());
    }
    @Test void stage02OwnerExpiredCancellationCommitsOneExpiryOutcomeAndIsIdempotent() throws Exception {
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        billingFixtureOrder=seedBillingOrder(companyA,true);
        BrowserAuthentication authenticated=authenticateOwner();
        var cancellation=request(post("/api/v1/billing/orders/"+billingFixtureOrder+"/cancel"),A)
            .cookie(authenticated.cookie()).header("Origin","https://"+A).header("X-CSRF-TOKEN",authenticated.csrf())
            .header("Idempotency-Key","expired-cancellation-key-123")
            .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
            .content("{\"expectedVersion\":1}");

        mvc.perform(cancellation).andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("EXPIRED"))
            .andExpect(jsonPath("$.version").value(2));
        mvc.perform(cancellation).andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("EXPIRED"))
            .andExpect(jsonPath("$.version").value(2));
        mvc.perform(request(post("/api/v1/billing/orders/"+billingFixtureOrder+"/cancel"),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A).header("X-CSRF-TOKEN",authenticated.csrf())
                .header("Idempotency-Key","different-cancellation-key-123")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":1}"))
            .andExpect(status().isConflict());
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.financial_audit_details
            WHERE order_id=? AND operation='EXPIRE_ORDER' AND resulting_state='EXPIRED'
            """,Long.class,billingFixtureOrder)).isEqualTo(1L);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.order_idempotency
            WHERE order_id=? AND operation='CANCEL_ORDER'
              AND idempotency_digest=?
            """,Long.class,billingFixtureOrder,
            com.saaserp.erp.platform.billing.application.BillingService.digestIdempotencyKey(
                "expired-cancellation-key-123"))).isEqualTo(1L);
    }
    @Test void stage02OwnerCannotReadOrCancelAnotherCompanyOrder() throws Exception {
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        billingFixtureOrder=seedBillingOrder(companyB,false);
        BrowserAuthentication authenticated=authenticateOwner();

        mvc.perform(request(get("/api/v1/billing/companies/"+companyB+"/orders"),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A))
            .andExpect(status().isForbidden());
        mvc.perform(request(get("/api/v1/billing/orders/"+billingFixtureOrder),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A))
            .andExpect(status().isNotFound());
        mvc.perform(request(post("/api/v1/billing/orders/"+billingFixtureOrder+"/cancel"),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A).header("X-CSRF-TOKEN",authenticated.csrf())
                .header("Idempotency-Key","cross-company-cancel-key-123")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":1}"))
            .andExpect(status().isNotFound());
        assertThat(fixtures.queryForObject("SELECT state FROM billing.orders WHERE id=?",
            String.class,billingFixtureOrder)).isEqualTo("PENDING_PAYMENT");
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.financial_audit_details WHERE order_id=?",
            Long.class,billingFixtureOrder)).isZero();
    }
    @Test void stage02BillingRequiresOwnerRoleAndCurrentMembershipAndAccount() throws Exception {
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        authenticateWithMfa();
        for(String role:List.of("ADMIN","MANAGER","CASHIER")) {
            fixtures.update("UPDATE platform.company_memberships SET auth_role=? WHERE account_id=? AND company_id=?",
                role,account,companyA);
            BrowserAuthentication authenticated=authenticateWithMfa();
            mvc.perform(request(post("/api/v1/billing/orders"),A).cookie(authenticated.cookie())
                    .header("Origin","https://"+A).header("X-CSRF-TOKEN",authenticated.csrf())
                    .header("Idempotency-Key","role-denied-billing-key-123")
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .content("{\"companyId\":\""+companyA+"\",\"planVersionId\":\""+UUID.randomUUID()+"\"}"))
                .andExpect(status().isForbidden());
        }
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication current=authenticateOwner();
        fixtures.update("UPDATE platform.company_memberships SET membership_status='SUSPENDED' WHERE account_id=? AND company_id=?",
            account,companyA);
        mvc.perform(request(get("/api/v1/billing/companies/"+companyA+"/orders"),A)
                .cookie(current.cookie()).header("Origin","https://"+A))
            .andExpect(status().isUnauthorized());
        fixtures.update("UPDATE platform.company_memberships SET membership_status='ACTIVE' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication reauthenticated=authenticateOwner();
        fixtures.update("UPDATE platform.company_memberships SET membership_status='REMOVED' WHERE account_id=? AND company_id=?",
            account,companyA);
        mvc.perform(request(get("/api/v1/billing/companies/"+companyA+"/orders"),A)
                .cookie(reauthenticated.cookie()).header("Origin","https://"+A))
            .andExpect(status().isUnauthorized());
        fixtures.update("UPDATE platform.company_memberships SET membership_status='ACTIVE' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication accountSession=authenticateOwner();
        fixtures.update("UPDATE platform.accounts SET status='SUSPENDED' WHERE id=?",account);
        mvc.perform(request(get("/api/v1/billing/companies/"+companyA+"/orders"),A)
                .cookie(accountSession.cookie()).header("Origin","https://"+A))
            .andExpect(status().isUnauthorized());
    }
    @Test void stage02OwnerCannotSupplyPriceOrBuyAnUnpublishedPlan() throws Exception {
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();

        mvc.perform(request(post("/api/v1/billing/orders"),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A).header("X-CSRF-TOKEN",authenticated.csrf())
                .header("Idempotency-Key","owner-forged-price-key-123")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"companyId\":\""+companyA+"\",\"planVersionId\":\""+UUID.randomUUID()
                    +"\",\"amount\":0.01,\"currency\":\"LKR\"}"))
            .andExpect(status().isBadRequest());
        UUID unpublished=fixtures.queryForObject("""
            SELECT v.id FROM platform.catalog_plan_versions v
            JOIN platform.catalog_plan_families f ON f.id=v.plan_family_id
            JOIN platform.catalog_products p ON p.id=f.product_id
            WHERE p.code='mobile_shop' AND v.state='DRAFT'
            ORDER BY v.version_number LIMIT 1
            """,UUID.class);
        mvc.perform(request(post("/api/v1/billing/orders"),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A).header("X-CSRF-TOKEN",authenticated.csrf())
                .header("Idempotency-Key","owner-unpublished-plan-key-123")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"companyId\":\""+companyA+"\",\"planVersionId\":\""+unpublished+"\"}"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("billing_unavailable"));
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.orders WHERE account_id=? AND company_id=?
            """,Long.class,account,companyA)).isZero();
    }
    @Test void stage02OwnerCreatesReadsIdempotentlySnapshotsAndCancelsPublishedPlan() throws Exception {
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        String createKey="positive-create-"+UUID.randomUUID().toString().replace("-","");

        var created=createBillingOrder(authenticated,planVersion,createKey).andReturn();
        assertThat(created.getResponse().getStatus()).as(creationFailure(created)).isEqualTo(201);
        var order=json.readTree(created.getResponse().getContentAsString());
        UUID orderId=UUID.fromString(order.path("id").asText());
        ownedBillingOrders.add(orderId);
        assertThat(order.path("companyId").asText()).isEqualTo(companyA.toString());
        assertThat(order.path("planVersionId").asText()).isEqualTo(planVersion.toString());
        assertThat(order.path("amount").decimalValue()).isEqualByComparingTo("123.45");
        assertThat(order.path("currency").asText()).isEqualTo("LKR");
        assertThat(order.path("state").asText()).isEqualTo("PENDING_PAYMENT");
        assertThat(order.path("subscriptionTermSeconds").asInt()).isEqualTo(2_592_000);

        var repeated=createBillingOrder(authenticated,planVersion,createKey)
            .andExpect(status().isCreated()).andReturn();
        assertThat(json.readTree(repeated.getResponse().getContentAsString()).path("id").asText())
            .isEqualTo(orderId.toString());
        createBillingOrder(authenticated,UUID.randomUUID(),createKey)
            .andExpect(status().isConflict());

        mvc.perform(request(get("/api/v1/billing/orders/"+orderId),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(orderId.toString()))
            .andExpect(jsonPath("$.amount").value(123.45));
        mvc.perform(request(get("/api/v1/billing/companies/"+companyA+"/orders"),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.items[0].id").value(orderId.toString()));

        assertThat(fixtures.queryForObject("SELECT amount FROM billing.orders WHERE id=?",
            java.math.BigDecimal.class,orderId)).isEqualByComparingTo("123.45");
        assertThat(fixtures.queryForObject("""
            SELECT feature_snapshot->0->>'code' FROM billing.orders WHERE id=?
            """,String.class,orderId)).isEqualTo(BILLING_FIXTURE_FEATURE);
        assertThat(fixtures.queryForObject("""
            SELECT (feature_snapshot->0->>'quantityValue')::bigint
            FROM billing.orders WHERE id=?
            """,Long.class,orderId)).isEqualTo(7L);
        assertBillingCreateEffects(orderId,createKey,1);

        UUID laterVersion=publishNextBillingVersion(67890,9);
        assertThat(fixtures.queryForObject("""
            SELECT price_minor_units FROM platform.catalog_plan_versions WHERE id=?
            """,Long.class,laterVersion)).isEqualTo(67890L);
        assertThat(fixtures.queryForObject("""
            SELECT price_minor_units FROM platform.catalog_plan_versions WHERE id=?
            """,Long.class,planVersion)).isEqualTo(12345L);
        assertThat(fixtures.queryForObject("""
            SELECT state='PUBLISHED' FROM platform.catalog_plan_versions WHERE id=?
            """,Boolean.class,laterVersion)).isTrue();
        mvc.perform(request(get("/api/v1/billing/orders/"+orderId),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.planVersionId").value(planVersion.toString()))
            .andExpect(jsonPath("$.amount").value(123.45));
        assertThat(fixtures.queryForObject("""
            SELECT (feature_snapshot->0->>'quantityValue')::bigint
            FROM billing.orders WHERE id=?
            """,Long.class,orderId)).isEqualTo(7L);

        String cancelKey="eligible-cancel-"+UUID.randomUUID().toString().replace("-","");
        cancelBillingOrder(authenticated,orderId,1,cancelKey)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("CANCELLED"))
            .andExpect(jsonPath("$.version").value(2));
        cancelBillingOrder(authenticated,orderId,1,cancelKey)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("CANCELLED"))
            .andExpect(jsonPath("$.version").value(2));
        cancelBillingOrder(authenticated,orderId,2,cancelKey)
            .andExpect(status().isConflict());
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.financial_audit_details
            WHERE order_id=? AND operation='CANCEL_ORDER' AND resulting_state='CANCELLED'
            """,Long.class,orderId)).isEqualTo(1L);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.order_idempotency
            WHERE order_id=? AND operation='CANCEL_ORDER' AND idempotency_digest=?
            """,Long.class,orderId,
            com.saaserp.erp.platform.billing.application.BillingService.digestIdempotencyKey(cancelKey)))
            .isEqualTo(1L);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.notification_deliveries
            WHERE account_id=? AND company_id=? AND kind='BILLING_ORDER_CANCELLED'
              AND template_parameters->>'orderId'=?
            """,Long.class,account,companyA,orderId.toString())).isEqualTo(1L);
    }

    @Test
    @Transactional
    void stage03OwnerCheckoutAndSignedSimulatorEventsRemainNonEntitling() throws Exception {
        TestTransaction.flagForRollback();
        TestTransaction.end();
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        fixtures.update("UPDATE platform.auth_companies SET entitled=false WHERE id=?",companyA);
        BrowserAuthentication authenticated=authenticateOwner();

        var created=createBillingOrder(authenticated,planVersion,
            "stage03-order-"+UUID.randomUUID().toString().replace("-",""))
            .andExpect(status().isCreated()).andReturn();
        UUID orderId=UUID.fromString(json.readTree(created.getResponse().getContentAsString())
            .path("id").asText());
        ownedBillingOrders.add(orderId);
        var otherCompanyOrder=seedBillingOrder(companyB,false);
        String path="/api/v1/billing/orders/"+orderId+"/payment-attempts";

        mvc.perform(request(post(path),A).cookie(authenticated.cookie())
                .header("Origin","https://"+A)
                .header("Idempotency-Key","stage03-csrf-missing-123"))
            .andExpect(status().isForbidden());
        mvc.perform(request(post("/api/v1/billing/orders/"+otherCompanyOrder
                    +"/payment-attempts"),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A)
                .header("X-CSRF-TOKEN",authenticated.csrf())
                .header("Idempotency-Key","stage03-cross-company-123"))
            .andExpect(status().isNotFound());
        billingFixtureOrder=otherCompanyOrder;

        String paymentKey="stage03-payment-"+UUID.randomUUID().toString().replace("-","");
        var started=mvc.perform(request(post(path),A).cookie(authenticated.cookie())
                .header("Origin","https://"+A).header("X-CSRF-TOKEN",authenticated.csrf())
                .header("Idempotency-Key",paymentKey))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.state").value("PENDING"))
            .andReturn();
        assertThat(started.getResponse().getContentAsString()).doesNotContain(PAYMENT_TEST_KEY);
        var startedBody=json.readTree(started.getResponse().getContentAsString());
        UUID attemptId=UUID.fromString(startedBody.path("id").asText());
        var repeated=mvc.perform(request(post(path),A).cookie(authenticated.cookie())
                .header("Origin","https://"+A).header("X-CSRF-TOKEN",authenticated.csrf())
                .header("Idempotency-Key",paymentKey))
            .andExpect(status().isCreated()).andReturn();
        assertThat(json.readTree(repeated.getResponse().getContentAsString())
            .path("id").asText()).isEqualTo(attemptId.toString());
        mvc.perform(request(post(path),A).cookie(authenticated.cookie())
                .header("Origin","https://"+A).header("X-CSRF-TOKEN",authenticated.csrf())
                .header("Idempotency-Key","stage03-second-attempt-123"))
            .andExpect(status().isConflict());

        TestTransaction.start();
        try {
        Session browserSession=sessions.findById(decode(authenticated.cookie()));
        var sessionContext=(SecurityContextImpl)browserSession.getAttribute("SPRING_SECURITY_CONTEXT");
        SessionGrant grant=(SessionGrant)sessionContext.getAuthentication().getPrincipal();
        String providerOrderReference=billingPayments.getAttempt(
            grant,companyA,orderId,attemptId).providerOrderReference();
        var signed=simulator.settleAndSignEvent(providerOrderReference,"SUCCEEDED");
        byte[] altered=signed.payload().clone();
        altered[altered.length-1]^=1;
        assertThatThrownBy(()->paymentEvents.accept(
            altered,signed.keyId(),signed.issuedAt(),signed.signature()))
            .isInstanceOf(HmacPaymentEventAuthenticator.InvalidPaymentEvent.class);

        var receipt=paymentEvents.accept(
            signed.payload(),signed.keyId(),signed.issuedAt(),signed.signature());
        assertThat(receipt.duplicate()).isFalse();
        var firstProcessing=paymentEventWorker.processPending();
        assertThat(firstProcessing).singleElement().satisfies(completion -> {
            assertThat(completion.processingState()).isEqualTo("APPLIED");
            assertThat(completion.outcomeCode()).isEqualTo("SIMULATED_PAYMENT_VERIFIED");
            assertThat(completion.transactionId()).isNotNull();
        });
        var replay=paymentEvents.accept(
            signed.payload(),signed.keyId(),signed.issuedAt(),signed.signature());
        assertThat(replay.duplicate()).isTrue();
        assertThat(paymentEventWorker.processPending()).isEmpty();

        mvc.perform(request(get("/api/v1/billing/orders/"+orderId
                    +"/payment-attempts/"+attemptId),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("SUCCEEDED"));
        mvc.perform(request(get("/api/v1/billing/orders/"+orderId),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("SIMULATED_PAYMENT_VERIFIED"));
        assertThat(fixtures.queryForObject(
            "SELECT entitled FROM platform.auth_companies WHERE id=?",Boolean.class,companyA))
            .isFalse();
        mvc.perform(request(get("/api/v1/billing/simulator/events"),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A))
            .andExpect(status().isNotFound());

        var mismatchOrder=createBillingOrder(authenticated,planVersion,
            "stage03-mismatch-order-"+UUID.randomUUID().toString().replace("-",""))
            .andExpect(status().isCreated()).andReturn();
        UUID mismatchOrderId=UUID.fromString(json.readTree(
            mismatchOrder.getResponse().getContentAsString()).path("id").asText());
        String mismatchKey="stage03-mismatch-payment-"+UUID.randomUUID().toString().replace("-","");
        var mismatchAttemptResult=mvc.perform(request(post(
                    "/api/v1/billing/orders/"+mismatchOrderId+"/payment-attempts"),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A)
                .header("X-CSRF-TOKEN",authenticated.csrf())
                .header("Idempotency-Key",mismatchKey))
            .andExpect(status().isCreated()).andReturn();
        UUID mismatchAttemptId=UUID.fromString(json.readTree(
            mismatchAttemptResult.getResponse().getContentAsString()).path("id").asText());
        String mismatchReference=billingPayments.getAttempt(
            grant,companyA,mismatchOrderId,mismatchAttemptId).providerOrderReference();
        var staleSuccess=simulator.settleAndSignEvent(mismatchReference,"SUCCEEDED");
        simulator.settleAndSignEvent(mismatchReference,"FAILED");
        paymentEvents.accept(staleSuccess.payload(),staleSuccess.keyId(),
            staleSuccess.issuedAt(),staleSuccess.signature());
        assertThat(paymentEventWorker.processPending()).singleElement().satisfies(completion -> {
            assertThat(completion.processingState()).isEqualTo("RECONCILIATION_REQUIRED");
            assertThat(completion.outcomeCode()).isEqualTo("PROVIDER_STATE_MISMATCH");
            assertThat(completion.transactionId()).isNull();
        });
        mvc.perform(request(get("/api/v1/billing/orders/"+mismatchOrderId
                    +"/payment-attempts/"+mismatchAttemptId),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("REVIEW"));
        mvc.perform(request(get("/api/v1/billing/orders/"+mismatchOrderId),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("PENDING_PAYMENT"));
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.payment_transactions WHERE order_id=?
            """,Long.class,mismatchOrderId)).isZero();
        assertThat(fixtures.queryForObject(
            "SELECT entitled FROM platform.auth_companies WHERE id=?",Boolean.class,companyA))
            .isFalse();
        } finally {
            TestTransaction.flagForRollback();
            TestTransaction.end();
        }
    }

    @Test
    @Transactional
    void stage03SignedEventsRejectBadProofStaleTimestampAndInvalidCurrency() throws Exception {
        TestTransaction.flagForRollback();
        TestTransaction.end();
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        PaymentFixture payment=createPaymentFixture(authenticated,planVersion,"invalid-proof");

        var invalidProof=signPaymentEvent("bad-proof-"+RUN,payment.providerOrderReference(),
            "sim-txn-bad-proof",new java.math.BigDecimal("123.45"),"LKR","SUCCEEDED");
        String invalidSignature=(invalidProof.signature().charAt(0)=='0'?"1":"0")
            +invalidProof.signature().substring(1);
        assertThatThrownBy(()->paymentEvents.accept(invalidProof.payload(),invalidProof.keyId(),
            invalidProof.issuedAt(),invalidSignature))
            .isInstanceOf(HmacPaymentEventAuthenticator.InvalidPaymentEvent.class);

        String staleId="stale-proof-"+RUN;
        var stale=signPaymentEvent(staleId,Instant.now().minus(java.time.Duration.ofMinutes(6)),
            payment.providerOrderReference(),"sim-txn-stale",
            new java.math.BigDecimal("123.45"),"LKR","SUCCEEDED");
        assertThatThrownBy(()->paymentEvents.accept(stale.payload(),stale.keyId(),
            stale.issuedAt(),stale.signature()))
            .isInstanceOf(HmacPaymentEventAuthenticator.InvalidPaymentEvent.class);

        String currencyId="invalid-currency-"+RUN;
        var invalidCurrency=signPaymentEvent(currencyId,payment.providerOrderReference(),
            "sim-txn-currency",new java.math.BigDecimal("123.45"),"USD","SUCCEEDED");
        assertThatThrownBy(()->paymentEvents.accept(invalidCurrency.payload(),
            invalidCurrency.keyId(),invalidCurrency.issuedAt(),invalidCurrency.signature()))
            .isInstanceOf(HmacPaymentEventAuthenticator.InvalidPaymentEvent.class);

        for(String eventId:List.of("bad-proof-"+RUN,staleId,currencyId)) {
            assertThat(fixtures.queryForObject(
                "SELECT count(*) FROM billing.payment_event_receipts WHERE event_id=?",
                Long.class,eventId)).isZero();
        }
        assertThat(billingPayments.getAttempt(ownerGrant(authenticated),companyA,
            payment.orderId(),payment.attemptId()).state().name()).isEqualTo("PENDING");
    }

    @Test
    @Transactional
    void stage03IndependentRetrievalMismatchesCannotCreateVerifiedPayments() throws Exception {
        TestTransaction.flagForRollback();
        TestTransaction.end();
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        fixtures.update("UPDATE platform.auth_companies SET entitled=false WHERE id=?",companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        var payments=new ArrayList<PaymentFixture>();
        var retrievals=new HashMap<String,PaymentGateway.RetrievalResult>();
        int index=0;
        for(String mismatch:List.of("AMOUNT","CURRENCY","PROVIDER","ENVIRONMENT")) {
            PaymentFixture payment=createPaymentFixture(authenticated,planVersion,
                "retrieval-"+mismatch.toLowerCase(java.util.Locale.ROOT));
            payments.add(payment);
            String transaction="sim-txn-retrieval-"+index++;
            var event=signPaymentEvent("retrieval-"+mismatch.toLowerCase(java.util.Locale.ROOT)
                    +"-"+RUN,payment.providerOrderReference(),transaction,
                new java.math.BigDecimal("123.45"),"LKR","SUCCEEDED");
            paymentEvents.accept(event.payload(),event.keyId(),event.issuedAt(),event.signature());
            String provider="PROVIDER".equals(mismatch)?"PAYHERE":"INTERNAL_SIMULATOR";
            String environment="ENVIRONMENT".equals(mismatch)?"DEVELOPMENT":"TEST";
            java.math.BigDecimal amount="AMOUNT".equals(mismatch)
                ?new java.math.BigDecimal("123.46"):new java.math.BigDecimal("123.45");
            String currency="CURRENCY".equals(mismatch)?"USD":"LKR";
            retrievals.put(payment.providerOrderReference(),retrieval(provider,environment,
                payment.providerOrderReference(),transaction,amount,currency,"SUCCEEDED"));
        }

        TestTransaction.start();
        try {
            var completions=scriptedWorker(retrievals).processPending();
            assertThat(completions).hasSize(payments.size());
            assertThat(completions).extracting(
                PaymentEventRepository.Completion::outcomeCode)
                .containsExactlyInAnyOrder("AMOUNT_MISMATCH","CURRENCY_MISMATCH",
                    "RETRIEVAL_IDENTITY_MISMATCH","RETRIEVAL_IDENTITY_MISMATCH");
            for(var completion:completions) {
                assertThat(completion.processingState()).isEqualTo("RECONCILIATION_REQUIRED");
                assertThat(completion.transactionId()).isNull();
                assertThat(completion.attemptState()).isEqualTo("REVIEW");
            }
            for(PaymentFixture payment:payments) {
                assertThat(billingPayments.getAttempt(ownerGrant(authenticated),companyA,
                    payment.orderId(),payment.attemptId()).state().name()).isEqualTo("REVIEW");
                assertOrderState(authenticated,payment.orderId(),"PENDING_PAYMENT");
            }
            assertThat(fixtures.queryForObject(
                "SELECT entitled FROM platform.auth_companies WHERE id=?",
                Boolean.class,companyA)).isFalse();
            for(PaymentFixture payment:payments) {
                assertThat(fixtures.queryForObject(
                    "SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",
                    Long.class,payment.orderId())).isZero();
            }
        } finally {
            TestTransaction.flagForRollback();
            TestTransaction.end();
        }
    }

    @Test
    @Transactional
    void stage03UnknownReferenceAndRestartedSimulatorCannotVerifyPayment() throws Exception {
        TestTransaction.flagForRollback();
        TestTransaction.end();
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        PaymentFixture known=createPaymentFixture(authenticated,planVersion,"restart-unknown");
        String unknownReference="sim-"+UUID.randomUUID();

        var knownEvent=signPaymentEvent("restart-known-"+RUN,
            known.providerOrderReference(),"sim-txn-restart",
            new java.math.BigDecimal("123.45"),"LKR","SUCCEEDED");
        var unknownEvent=signPaymentEvent("unknown-reference-"+RUN,unknownReference,
            "sim-txn-unknown",new java.math.BigDecimal("123.45"),"LKR","SUCCEEDED");
        paymentEvents.accept(knownEvent.payload(),knownEvent.keyId(),
            knownEvent.issuedAt(),knownEvent.signature());
        paymentEvents.accept(unknownEvent.payload(),unknownEvent.keyId(),
            unknownEvent.issuedAt(),unknownEvent.signature());

        var restartedGateway=new SimulatorPaymentGateway("TEST",java.time.Clock.systemUTC(),
            json,paymentEventAuthenticator);
        var completions=new PaymentEventWorker(paymentEventRepository,restartedGateway)
            .processPending();
        assertThat(completions).hasSize(2);
        assertThat(completions).extracting(
            PaymentEventRepository.Completion::outcomeCode)
            .containsExactlyInAnyOrder("RETRIEVAL_NOT_FOUND","UNKNOWN_ATTEMPT_REFERENCE");
        assertThat(completions).allSatisfy(completion -> {
            assertThat(completion.processingState()).isEqualTo("RECONCILIATION_REQUIRED");
            assertThat(completion.transactionId()).isNull();
        });
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.payment_event_receipts
            WHERE event_id IN (?,?) AND processing_state='RECONCILIATION_REQUIRED'
            """,Long.class,"restart-known-"+RUN,"unknown-reference-"+RUN)).isEqualTo(2L);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.payment_transactions WHERE order_id=?
            """,Long.class,known.orderId())).isZero();
        assertThat(billingPayments.getAttempt(ownerGrant(authenticated),companyA,
            known.orderId(),known.attemptId()).state().name()).isEqualTo("UNKNOWN");
        assertOrderState(authenticated,known.orderId(),"PENDING_PAYMENT");
    }

    @Test
    @Transactional
    void stage03ProviderTimeoutPersistsUnknownAndBlocksBlindCheckoutRetry() throws Exception {
        TestTransaction.flagForRollback();
        TestTransaction.end();
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        var created=createBillingOrder(authenticated,planVersion,
            "uncertain-checkout-"+UUID.randomUUID().toString().replace("-",""))
            .andExpect(status().isCreated()).andReturn();
        UUID orderId=UUID.fromString(json.readTree(created.getResponse().getContentAsString())
            .path("id").asText());
        ownedBillingOrders.add(orderId);
        String idempotencyKey="uncertain-key-"+UUID.randomUUID().toString().replace("-","");
        var initiationCalls=new java.util.concurrent.atomic.AtomicInteger();
        PaymentGateway uncertainGateway=new PaymentGateway() {
            @Override public String providerCode() { return "INTERNAL_SIMULATOR"; }
            @Override public String environment() { return "TEST"; }
            @Override public CheckoutResult initiate(CheckoutRequest request) {
                initiationCalls.incrementAndGet();
                throw new PaymentGateway.OutcomeUnknown(
                    new java.util.concurrent.TimeoutException("Provider response timed out"));
            }
            @Override public RetrievalResult retrieve(String providerOrderReference) {
                return retrieval("INTERNAL_SIMULATOR","TEST",providerOrderReference,
                    null,null,null,"UNAVAILABLE");
            }
        };
        var beanFactory=new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        beanFactory.registerSingleton("uncertainTestGateway",uncertainGateway);
        var isolatedService=new BillingPaymentService(authorization,billingPaymentRepository,
            beanFactory.getBeanProvider(PaymentGateway.class),"TEST");
        SessionGrant actor=ownerGrant(authenticated);

        var uncertain=isolatedService.initiate(actor,companyA,orderId,idempotencyKey);
        assertThat(uncertain.state().name()).isEqualTo("UNKNOWN");
        assertThat(isolatedService.initiate(actor,companyA,orderId,idempotencyKey))
            .isEqualTo(uncertain);
        assertThat(initiationCalls).hasValue(1);
        startPaymentRequest(authenticated,orderId,idempotencyKey)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.state").value("UNKNOWN"));
        startPaymentRequest(authenticated,orderId,
            "uncertain-different-key-"+UUID.randomUUID().toString().replace("-",""))
            .andExpect(status().isConflict());
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.payment_attempts
            WHERE order_id=? AND state='UNKNOWN' AND checkout_outcome='UNCERTAIN'
            """,Long.class,orderId)).isEqualTo(1L);
    }

    @Test
    @Transactional
    void stage03UnavailableRetrievalRemainsUnverifiedAndUncertain() throws Exception {
        TestTransaction.flagForRollback();
        TestTransaction.end();
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        PaymentFixture payment=createPaymentFixture(authenticated,planVersion,"retrieval-unavailable");
        var event=signPaymentEvent("unavailable-"+RUN,payment.providerOrderReference(),
            "sim-txn-unavailable",new java.math.BigDecimal("123.45"),"LKR","SUCCEEDED");

        TestTransaction.start();
        try {
            paymentEvents.accept(event.payload(),event.keyId(),event.issuedAt(),event.signature());
            var unavailable=retrieval("INTERNAL_SIMULATOR","TEST",
                payment.providerOrderReference(),null,null,null,"UNAVAILABLE");
            var completion=scriptedWorker(
                Map.of(payment.providerOrderReference(),unavailable)).processPending().getFirst();
            assertThat(completion.processingState()).isEqualTo("RECONCILIATION_REQUIRED");
            assertThat(completion.outcomeCode()).isEqualTo("RETRIEVAL_UNAVAILABLE");
            assertThat(completion.attemptState()).isEqualTo("UNKNOWN");
            assertThat(completion.transactionId()).isNull();
            assertOrderState(authenticated,payment.orderId(),"PENDING_PAYMENT");
            assertThat(fixtures.queryForObject("""
                SELECT count(*) FROM billing.payment_transactions WHERE order_id=?
                """,Long.class,payment.orderId())).isZero();
        } finally {
            TestTransaction.flagForRollback();
            TestTransaction.end();
        }
    }

    @Test
    @Transactional
    void stage03DefinitiveFailureAndCancellationDoNotVerifyOrders() throws Exception {
        TestTransaction.flagForRollback();
        TestTransaction.end();
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        var payments=List.of(
            createPaymentFixture(authenticated,planVersion,"definitive-failure"),
            createPaymentFixture(authenticated,planVersion,"definitive-cancel"));

        TestTransaction.start();
        try {
            for(int i=0;i<payments.size();i++) {
                String state=i==0?"FAILED":"CANCELLED";
                var event=simulator.settleAndSignEvent(
                    payments.get(i).providerOrderReference(),state);
                paymentEvents.accept(event.payload(),event.keyId(),event.issuedAt(),event.signature());
            }
            var completions=paymentEventWorker.processPending();
            assertThat(completions).hasSize(2);
            assertThat(completions).extracting(
                PaymentEventRepository.Completion::outcomeCode)
                .containsExactlyInAnyOrder("FAILED","CANCELLED");
            assertThat(completions).allSatisfy(completion -> {
                assertThat(completion.processingState()).isEqualTo("APPLIED");
                assertThat(completion.transactionId()).isNull();
            });
            assertOrderState(authenticated,payments.getFirst().orderId(),"PENDING_PAYMENT");
            assertOrderState(authenticated,payments.getLast().orderId(),"PENDING_PAYMENT");
            for(PaymentFixture payment:payments) {
                assertThat(fixtures.queryForObject("""
                    SELECT count(*) FROM billing.payment_transactions WHERE order_id=?
                    """,Long.class,payment.orderId())).isZero();
            }
            assertThat(fixtures.queryForObject(
                "SELECT entitled FROM platform.auth_companies WHERE id=?",
                Boolean.class,companyA)).isTrue();
        } finally {
            TestTransaction.flagForRollback();
            TestTransaction.end();
        }
    }

    @Test
    void stage03DifferentEventIdsForSameSuccessfulTransactionApplyOnlyOnce() throws Exception {
        assertSameSuccessfulTransactionAppliesOnce(false);
    }

    @Autowired private com.saaserp.erp.platform.billing.application.PaymentReconciliationRepository reconciliation;
    @Autowired private com.saaserp.erp.platform.billing.application.SubscriptionService subscriptions;

    @Test
    void stage05VerifiedOrderWaitsForTrustedReadinessThenGrantsExactly720Hours() throws Exception {
        var owner=preparePayHereOwner();var payment=stage05PaidOrder(owner,"95001");
        var schemas=fixtures.queryForList("SELECT nspname FROM pg_catalog.pg_namespace ORDER BY nspname",String.class);
        var allocated=stage05Allocate(owner,payment.orderId()).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("PENDING_READINESS")).andExpect(jsonPath("$.validFrom").isEmpty()).andReturn();
        UUID period=UUID.fromString(json.readTree(allocated.getResponse().getContentAsString()).path("id").asText());
        stage05Allocate(owner,payment.orderId()).andExpect(jsonPath("$.id").value(period.toString()));
        assertThat(authorization.permitsCompany(stage05Grant(owner),companyA,new com.saaserp.erp.platform.authorization.domain.Permission("company.roles.manage"))).isFalse();
        UUID event=stage05Event(payment);UUID token=fixtures.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,event);
        assertThatThrownBy(()->runtime.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID())).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(()->fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID())).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(stage05RecordReadiness(event,token)).isEqualTo("READY");
        var before=fixtures.queryForObject("SELECT clock_timestamp()",java.sql.Timestamp.class).toInstant();
        assertThat(fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID())).isEqualTo("ACKNOWLEDGED");
        var snapshot=fixtures.queryForMap("SELECT valid_from,valid_until FROM billing.subscription_periods WHERE id=?",period);
        assertThat(((java.sql.Timestamp)snapshot.get("valid_from")).toInstant()).isAfterOrEqualTo(before);
        assertThat(fixtures.queryForObject("SELECT extract(epoch FROM(valid_until-valid_from))::bigint FROM billing.subscription_periods WHERE id=?",Long.class,period)).isEqualTo(2592000L);
        assertThat(authorization.permitsCompany(stage05Grant(owner),companyA,new com.saaserp.erp.platform.authorization.domain.Permission("company.roles.manage"))).isTrue();
        assertThat(subscriptions.permits(stage05Grant(owner),new com.saaserp.erp.platform.authorization.domain.Permission("company.billing.read"),"mobile_shop",BILLING_FIXTURE_FEATURE,7)).isTrue();
        assertThat(subscriptions.permits(stage05Grant(owner),new com.saaserp.erp.platform.authorization.domain.Permission("company.billing.read"),"mobile_shop",BILLING_FIXTURE_FEATURE,8)).isFalse();
        assertThat(subscriptions.permits(stage05Grant(owner),new com.saaserp.erp.platform.authorization.domain.Permission("company.billing.read"),"mobile_shop","undefined.feature",0)).isFalse();
        fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID());
        assertThat(fixtures.queryForMap("SELECT valid_from,valid_until FROM billing.subscription_periods WHERE id=?",period)).isEqualTo(snapshot);
        assertThatThrownBy(()->fixtures.update("UPDATE billing.subscription_periods SET valid_until=valid_until+interval '1 hour' WHERE id=?",period)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(fixtures.queryForObject("SELECT entitled FROM platform.auth_companies WHERE id=?",Boolean.class,companyA)).isFalse();
        assertThat(fixtures.queryForList("SELECT nspname FROM pg_catalog.pg_namespace ORDER BY nspname",String.class)).isEqualTo(schemas);
    }

    @Test
    void stage05ReadinessFailureDoesNotConsumeTimeAndStaleAcknowledgementCannotActivate() throws Exception {
        var owner=preparePayHereOwner();var payment=stage05PaidOrder(owner,"95002");stage05Allocate(owner,payment.orderId()).andExpect(status().isOk());
        UUID event=stage05Event(payment);UUID old=fixtures.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,event);
        fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,false,?)",String.class,event,old,UUID.randomUUID());
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.subscription_periods WHERE order_id=? AND valid_from IS NULL AND valid_until IS NULL",Long.class,payment.orderId())).isOne();
        fixtures.update("UPDATE billing.provisioning_outbox SET next_at=clock_timestamp()-interval '1 second' WHERE id=?",event);
        UUID current=fixtures.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,event);
        assertThatThrownBy(()->fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,old,UUID.randomUUID())).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(stage05RecordReadiness(event,current)).isEqualTo("READY");
        fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,current,UUID.randomUUID());
        assertThatThrownBy(()->fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,false,?)",String.class,event,current,UUID.randomUUID())).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(fixtures.queryForObject("SELECT state FROM billing.subscription_periods WHERE order_id=?",String.class,payment.orderId())).isEqualTo("ALLOCATED");
    }

    @Test
    void stage02eMissingEvidenceStaleEvidenceAndWrongBindingCannotActivate() throws Exception {
        var owner=preparePayHereOwner();var payment=stage05PaidOrder(owner,"95201");
        stage05Allocate(owner,payment.orderId()).andExpect(status().isOk());
        UUID event=stage05Event(payment);
        UUID token=fixtures.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,event);

        assertThatThrownBy(()->fixtures.queryForObject(
            "SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID()))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.subscription_periods WHERE order_id=? AND state='PENDING_READINESS'",Long.class,payment.orderId())).isOne();

        UUID generation=UUID.randomUUID();
        assertThat(stage05RecordReadiness(event,token,generation)).isEqualTo("READY");
        fixtures.update("UPDATE billing.provisioning_outbox SET readiness_generation=? WHERE id=?",UUID.randomUUID(),event);
        assertThatThrownBy(()->fixtures.queryForObject(
            "SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID()))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(fixtures.queryForObject("SELECT valid_from IS NULL FROM billing.subscription_periods WHERE order_id=?",Boolean.class,payment.orderId())).isTrue();
    }

    @Test
    void stage02eExpiredLeaseProductWithdrawalAndTenantMismatchFailClosed() throws Exception {
        var owner=preparePayHereOwner();var payment=stage05PaidOrder(owner,"95202");
        stage05Allocate(owner,payment.orderId()).andExpect(status().isOk());
        UUID event=stage05Event(payment);
        UUID token=fixtures.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,event);
        UUID generation=UUID.randomUUID();
        assertThat(stage05RecordReadiness(event,token,generation)).isEqualTo("READY");

        fixtures.update("UPDATE billing.provisioning_outbox SET lease_until=clock_timestamp()-interval '1 second' WHERE id=?",event);
        assertThatThrownBy(()->fixtures.queryForObject(
            "SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID()))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);

        fixtures.update("UPDATE billing.provisioning_outbox SET lease_token=?,lease_until=clock_timestamp()+interval '45 seconds',state='PROCESSING' WHERE id=?",token,event);
        setBillingProductProvisioning(false);
        assertThatThrownBy(()->fixtures.queryForObject(
            "SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID()))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);
        setBillingProductProvisioning(true);

        new org.springframework.transaction.support.TransactionTemplate(
            new org.springframework.jdbc.datasource.DataSourceTransactionManager(fixtures.getDataSource()))
            .executeWithoutResult(tx->{
                fixtures.execute("ALTER TABLE platform.catalog_products DISABLE TRIGGER catalog_products_controlled_mutation");
                try {
                    assertThat(fixtures.update("UPDATE platform.catalog_products SET provisioning_supported=true WHERE code='salon'")).isOne();
                } finally {
                    fixtures.execute("ALTER TABLE platform.catalog_products ENABLE TRIGGER catalog_products_controlled_mutation");
                }
                assertThat(fixtures.update("UPDATE platform.company_profiles SET selected_product_id=(SELECT id FROM platform.catalog_products WHERE code='salon') WHERE company_id=?",companyA)).isOne();
                assertThatThrownBy(()->fixtures.queryForObject(
                    "SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID()))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
                tx.setRollbackOnly();
            });
        assertThat(fixtures.queryForObject("SELECT valid_from IS NULL FROM billing.subscription_periods WHERE order_id=?",Boolean.class,payment.orderId())).isTrue();
    }

    @Test
    void stage02eDuplicateReplayAndConcurrentActivationHaveOneOutcome() throws Exception {
        var owner=preparePayHereOwner();var payment=stage05PaidOrder(owner,"95203");
        stage05Allocate(owner,payment.orderId()).andExpect(status().isOk());
        UUID event=stage05Event(payment);
        UUID token=fixtures.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,event);
        UUID generation=UUID.randomUUID();
        assertThat(stage05RecordReadiness(event,token,generation)).isEqualTo("READY");
        assertThatThrownBy(()->stage05RecordReadiness(event,token,UUID.randomUUID()))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);

        try (ExecutorService pool=Executors.newFixedThreadPool(2)) {
            var calls=pool.invokeAll(List.of(
                ()->fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID()),
                ()->fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID())));
            assertThat(calls.get(0).get()).isIn("ACKNOWLEDGED");
            assertThat(calls.get(1).get()).isIn("ACKNOWLEDGED");
        }
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.subscription_periods WHERE order_id=? AND state='ALLOCATED'",Long.class,payment.orderId())).isOne();
        assertThat(fixtures.queryForObject("SELECT extract(epoch FROM(valid_until-valid_from))::bigint FROM billing.subscription_periods WHERE order_id=?",Long.class,payment.orderId())).isEqualTo(2592000L);
        assertThat(fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID())).isEqualTo("ACKNOWLEDGED");
    }

    @Test
    void stage02eActivationRollbackRestoresOutboxAndPaidTime() throws Exception {
        var owner=preparePayHereOwner();var payment=stage05PaidOrder(owner,"95204");
        stage05Allocate(owner,payment.orderId()).andExpect(status().isOk());
        UUID event=stage05Event(payment);
        UUID token=fixtures.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,event);
        assertThat(stage05RecordReadiness(event,token,UUID.randomUUID())).isEqualTo("READY");
        stage05FailOperation(payment.orderId(),"ACTIVATE_SUBSCRIPTION");
        assertThatThrownBy(()->fixtures.queryForObject(
            "SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID()))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(fixtures.queryForObject("SELECT state FROM billing.provisioning_outbox WHERE id=?",String.class,event)).isEqualTo("PROCESSING");
        assertThat(fixtures.queryForObject("SELECT valid_from IS NULL FROM billing.subscription_periods WHERE order_id=?",Boolean.class,payment.orderId())).isTrue();
        removeBillingRollbackHook();
        assertThat(fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID())).isEqualTo("ACKNOWLEDGED");
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.financial_audit_details WHERE order_id=? AND operation='ACTIVATE_SUBSCRIPTION'",Long.class,payment.orderId())).isOne();
    }

    @Test
    void stage05EarlyRenewalsQueueFromLatestCommittedEndAndConcurrentAllocationIsUnique() throws Exception {
        var owner=preparePayHereOwner();var first=stage05PaidOrder(owner,"95003");stage05Allocate(owner,first.orderId()).andExpect(status().isOk());stage05Ready(first);
        var second=stage05PaidOrder(owner,"95004");
        var gate=new java.util.concurrent.CountDownLatch(1);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var a=pool.submit(()->{gate.await();return subscriptions.allocate(stage05Grant(owner),second.orderId());});
            var b=pool.submit(()->{gate.await();return subscriptions.allocate(stage05Grant(owner),second.orderId());});gate.countDown();
            assertThat(a.get(20,java.util.concurrent.TimeUnit.SECONDS).id()).isEqualTo(b.get(20,java.util.concurrent.TimeUnit.SECONDS).id());
        }
        var third=stage05PaidOrder(owner,"95005");stage05Allocate(owner,third.orderId()).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("SCHEDULED"));
        assertThat(fixtures.queryForObject("SELECT count(*) FROM(SELECT valid_from,lag(valid_until) OVER(ORDER BY sequence) AS prior FROM billing.subscription_periods WHERE company_id=?) p WHERE prior IS NOT NULL AND valid_from<>prior",Long.class,companyA)).isZero();
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.subscription_periods WHERE company_id=?",Long.class,companyA)).isEqualTo(3L);
    }

    @Test
    void stage05UndefinedDowngradeRejectedBeforePaymentAndAlreadyPaidOrderRetainedForReview() throws Exception {
        var owner=preparePayHereOwner();var first=createPayHereFixture(owner);
        UUID reduced=publishNextBillingVersion(12345,3);var alreadyPaid=createPayHereFixture(owner);
        reconciliation.complete(claimPayHere(first),retrieved(first,"95006","RECEIVED"));
        reconciliation.complete(claimPayHere(alreadyPaid),retrieved(alreadyPaid,"95007","RECEIVED"));
        stage05Allocate(owner,first.orderId()).andExpect(status().isOk());stage05Ready(first);
        createBillingOrder(owner,reduced,"stage05-rejected-order-123456").andExpect(status().isConflict());
        stage05Allocate(owner,alreadyPaid.orderId()).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("REVIEW"));
        assertOrderState(owner,alreadyPaid.orderId(),"PAYMENT_VERIFIED");
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,alreadyPaid.orderId())).isOne();
        assertThat(fixtures.queryForObject("SELECT (terms->'features'->0->>'quantityValue')::int FROM billing.subscription_periods WHERE order_id=?",Integer.class,first.orderId())).isEqualTo(7);
        assertThatThrownBy(()->fixtures.update("UPDATE billing.orders SET entitlement_snapshot='{}' WHERE id=?",first.orderId())).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void stage05LegacyBooleanAndUnverifiedOrCrossTenantOrdersCannotGrantAccess() throws Exception {
        var owner=preparePayHereOwner();fixtures.update("UPDATE platform.auth_companies SET entitled=true WHERE id=?",companyA);
        owner=authenticateOwner();
        assertThat(authorization.permitsCompany(stage05Grant(owner),companyA,new com.saaserp.erp.platform.authorization.domain.Permission("company.roles.manage"))).isFalse();
        assertThat(authorization.permitsCompany(stage05Grant(owner),companyA,new com.saaserp.erp.platform.authorization.domain.Permission("company.billing.purchase"))).isTrue();
        var unpaid=createPayHereFixture(owner);stage05Allocate(owner,unpaid.orderId()).andExpect(status().isConflict());
        billingFixtureOrder=seedBillingOrder(companyB,false);
        stage05Allocate(owner,billingFixtureOrder).andExpect(status().isNotFound());
        mvc.perform(request(post("/api/v1/billing/orders/"+unpaid.orderId()+"/subscription"),A).cookie(owner.cookie()).header("Origin","https://"+A)).andExpect(status().isForbidden());
    }

    @Test
    void stage05ExpiryIsAuthoritativeAndLateRenewalStartsNowWithoutLosingPortalAccess() throws Exception {
        var owner=preparePayHereOwner();var first=stage05PaidOrder(owner,"95101");stage05Ready(first);
        var grant=stage05Grant(owner);
        assertThat(authorization.permitsCompany(grant,companyA,new com.saaserp.erp.platform.authorization.domain.Permission("company.roles.manage"))).isTrue();
        new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(fixtures.getDataSource())).executeWithoutResult(tx->{
            fixtures.execute("ALTER TABLE billing.subscription_periods DISABLE TRIGGER billing_paid_period_immutable");
            try {fixtures.update("UPDATE billing.subscription_periods SET valid_from=x.now-interval '720 hours',valid_until=x.now FROM(SELECT clock_timestamp() AS now)x WHERE order_id=? AND company_id=?",first.orderId(),companyA);}
            finally {fixtures.execute("ALTER TABLE billing.subscription_periods ENABLE TRIGGER billing_paid_period_immutable");}
        });
        assertThat(authorization.permitsCompany(grant,companyA,new com.saaserp.erp.platform.authorization.domain.Permission("company.roles.manage"))).isFalse();
        mvc.perform(request(get("/api/v1/billing/orders/"+first.orderId()+"/subscription"),A).cookie(owner.cookie()).header("Origin","https://"+A)).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("EXPIRED"));
        assertThat(authorization.permitsCompany(grant,companyA,new com.saaserp.erp.platform.authorization.domain.Permission("company.billing.purchase"))).isTrue();
        var before=fixtures.queryForObject("SELECT clock_timestamp()",java.sql.Timestamp.class).toInstant();
        var late=stage05PaidOrder(owner,"95102");
        assertThat(fixtures.queryForObject("SELECT valid_from FROM billing.subscription_periods WHERE order_id=?",java.sql.Timestamp.class,late.orderId()).toInstant()).isAfterOrEqualTo(before);
        assertThat(authorization.permitsCompany(grant,companyA,new com.saaserp.erp.platform.authorization.domain.Permission("company.roles.manage"))).isTrue();
    }

    @Test
    void stage05VerifiedChargebackPreservesPeriodButMembershipSuspensionStillDeniesAccess() throws Exception {
        var owner=preparePayHereOwner();var payment=stage05PaidOrder(owner,"95103");stage05Ready(payment);
        var original=fixtures.queryForMap("SELECT state,valid_from,valid_until FROM billing.subscription_periods WHERE order_id=?",payment.orderId());
        payHereCallback(payHereBody(payment.providerOrderReference(),"chargeback-entitlement-hint","123.45","LKR","-3")).andExpect(status().isOk());
        reconciliation.complete(claimPayHere(payment),retrieved(payment,"95103","CHARGEBACKED"));
        assertOrderState(owner,payment.orderId(),"PAYMENT_REVIEW");
        assertThat(fixtures.queryForMap("SELECT state,valid_from,valid_until FROM billing.subscription_periods WHERE order_id=?",payment.orderId())).isEqualTo(original);
        assertThat(authorization.permitsCompany(stage05Grant(owner),companyA,new com.saaserp.erp.platform.authorization.domain.Permission("company.roles.manage"))).isTrue();
        fixtures.update("UPDATE platform.company_memberships SET membership_status='SUSPENDED' WHERE account_id=? AND company_id=?",account,companyA);
        assertThat(authorization.permitsCompany(stage05Grant(owner),companyA,new com.saaserp.erp.platform.authorization.domain.Permission("company.roles.manage"))).isFalse();
    }

    @Test
    void stage05AllocationAuditFailureRollsBackPaymentPeriodAndOutboxThenRecovers() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);var claim=claimPayHere(payment);
        stage05FailOperation(payment.orderId(),"ALLOCATE_SUBSCRIPTION");
        assertThatThrownBy(()->reconciliation.complete(claim,retrieved(payment,"95104","RECEIVED"))).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertOrderState(owner,payment.orderId(),"PENDING_PAYMENT");
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.subscription_periods WHERE order_id=?",Long.class,payment.orderId())).isZero();
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isZero();
        removeBillingRollbackHook();reconciliation.complete(claim,retrieved(payment,"95104","RECEIVED"));
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.subscription_periods WHERE order_id=?",Long.class,payment.orderId())).isOne();
        assertThat(stage05Event(payment)).isNotNull();
    }

    @Test
    void stage05ReadinessAuditFailureRollsBackActivationAndAcknowledgementTogether() throws Exception {
        var owner=preparePayHereOwner();var payment=stage05PaidOrder(owner,"95105");UUID event=stage05Event(payment);
        UUID token=fixtures.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,event);
        assertThat(stage05RecordReadiness(event,token)).isEqualTo("READY");
        stage05FailOperation(payment.orderId(),"ACTIVATE_SUBSCRIPTION");
        assertThatThrownBy(()->fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID())).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(fixtures.queryForObject("SELECT state FROM billing.provisioning_outbox WHERE id=?",String.class,event)).isEqualTo("PROCESSING");
        assertThat(fixtures.queryForObject("SELECT valid_from IS NULL FROM billing.subscription_periods WHERE order_id=?",Boolean.class,payment.orderId())).isTrue();
        removeBillingRollbackHook();fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID());
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.financial_audit_details WHERE order_id=? AND operation='ACTIVATE_SUBSCRIPTION'",Long.class,payment.orderId())).isOne();
    }

    @Test
    void stage05ProvisioningRetryExhaustionRetainsUnactivatedPaidPeriods() throws Exception {
        var owner=preparePayHereOwner();var payment=stage05PaidOrder(owner,"95106");UUID event=stage05Event(payment);
        for(int i=0;i<5;i++) {
            UUID token=fixtures.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,event);
            fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,false,?)",String.class,event,token,UUID.randomUUID());
            fixtures.update("UPDATE billing.provisioning_outbox SET next_at=clock_timestamp()-interval '1 second' WHERE id=?",event);
        }
        assertThat(fixtures.queryForObject("SELECT state FROM billing.provisioning_outbox WHERE id=?",String.class,event)).isEqualTo("DEAD_LETTER");
        assertThat(fixtures.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,event)).isNull();
        assertThat(fixtures.queryForObject("SELECT valid_from IS NULL FROM billing.subscription_periods WHERE order_id=?",Boolean.class,payment.orderId())).isTrue();
        assertOrderState(owner,payment.orderId(),"PAYMENT_VERIFIED");
    }

    private void stage05FailOperation(UUID order,String operation) {
        installPaymentEventAuditFailureHook(order);
        fixtures.execute("CREATE OR REPLACE FUNCTION billing."+rollbackFunctionName+"() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$ BEGIN IF NEW.order_id='"+order+"'::uuid AND NEW.operation='"+operation+"' THEN RAISE EXCEPTION USING ERRCODE='P0001',MESSAGE='Synthetic subscription persistence failure'; END IF; RETURN NEW; END; $$");
    }

    @Test
    void stage05CatalogueEmployeeStorageLimitsAreEnforcedWithoutInventedValues() throws Exception {
        var owner=preparePayHereOwner();UUID prior=billingFixturePlanVersion;
        UUID configured=createBillingDraftVersion(12345,7);
        fixtures.update("UPDATE platform.catalog_plan_versions SET employee_unlimited=false,employee_limit=2,storage_unlimited=false,storage_limit_bytes=1024 WHERE id=?",configured);
        fixtures.update("UPDATE platform.catalog_plan_versions SET state='RETIRED' WHERE id=?",prior);publishBillingDraft(configured);
        var payment=stage05PaidOrder(owner,"95107");stage05Ready(payment);
        var permission=new com.saaserp.erp.platform.authorization.domain.Permission("company.billing.read");
        assertThat(subscriptions.permitsLimit(stage05Grant(owner),permission,"mobile_shop",com.saaserp.erp.platform.billing.application.SubscriptionRepository.Limit.EMPLOYEES,2)).isTrue();
        assertThat(subscriptions.permitsLimit(stage05Grant(owner),permission,"mobile_shop",com.saaserp.erp.platform.billing.application.SubscriptionRepository.Limit.EMPLOYEES,3)).isFalse();
        assertThat(subscriptions.permitsLimit(stage05Grant(owner),permission,"mobile_shop",com.saaserp.erp.platform.billing.application.SubscriptionRepository.Limit.STORAGE_BYTES,1024)).isTrue();
        assertThat(subscriptions.permitsLimit(stage05Grant(owner),permission,"mobile_shop",com.saaserp.erp.platform.billing.application.SubscriptionRepository.Limit.STORAGE_BYTES,1025)).isFalse();
        assertThat(subscriptions.permitsLimit(stage05Grant(owner),permission,"salon",com.saaserp.erp.platform.billing.application.SubscriptionRepository.Limit.EMPLOYEES,0)).isFalse();
    }

    @Test
    void stage05ProvisioningEligibilityIsCurrentAndCannotBeQueriedByRuntime() throws Exception {
        var owner=preparePayHereOwner();var payment=stage05PaidOrder(owner,"95108");UUID event=stage05Event(payment);
        UUID token=fixtures.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,event);
        assertThat(fixtures.queryForObject("SELECT billing.provisioning_eligibility(?,?)",Boolean.class,event,token)).isTrue();
        assertThat(fixtures.queryForObject("SELECT billing.provisioning_eligibility(?,?)",Boolean.class,event,UUID.randomUUID())).isFalse();
        assertThatThrownBy(()->runtime.queryForObject("SELECT billing.provisioning_eligibility(?,?)",Boolean.class,event,token)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        setBillingProductProvisioning(false);
        assertThat(fixtures.queryForObject("SELECT billing.provisioning_eligibility(?,?)",Boolean.class,event,token)).isFalse();
        setBillingProductProvisioning(true);
        assertThat(stage05RecordReadiness(event,token)).isEqualTo("READY");
        fixtures.update("UPDATE platform.company_memberships SET membership_status='SUSPENDED' WHERE account_id=? AND company_id=?",account,companyA);
        assertThat(fixtures.queryForObject("SELECT billing.provisioning_eligibility(?,?)",Boolean.class,event,token)).isFalse();
        fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID());
        assertThat(fixtures.queryForObject("SELECT state FROM billing.subscription_periods WHERE order_id=?",String.class,payment.orderId())).isEqualTo("REVIEW");
        assertThat(fixtures.queryForObject("SELECT valid_from IS NULL FROM billing.subscription_periods WHERE order_id=?",Boolean.class,payment.orderId())).isTrue();
    }

    @Test void stage06CompanySessionCannotAccessPlatformFinancialAdministration() throws Exception {
        var owner=preparePayHereOwner();
        mvc.perform(request(get("/api/v1/platform/billing/orders"),A).cookie(owner.cookie()))
            .andExpect(status().isForbidden());
    }
    private PaymentFixture stage05PaidOrder(BrowserAuthentication owner,String transaction) throws Exception {
        var payment=createPayHereFixture(owner);
        reconciliation.complete(claimPayHere(payment),retrieved(payment,transaction,"RECEIVED"));return payment;
    }
    private ResultActions stage05Allocate(BrowserAuthentication owner,UUID order) throws Exception {
        return mvc.perform(request(post("/api/v1/billing/orders/"+order+"/subscription"),A).cookie(owner.cookie()).header("Origin","https://"+A).header("X-CSRF-TOKEN",owner.csrf()));
    }
    private SessionGrant stage05Grant(BrowserAuthentication owner) {
        return (SessionGrant)((SecurityContextImpl)sessions.findById(decode(owner.cookie())).getAttribute("SPRING_SECURITY_CONTEXT")).getAuthentication().getPrincipal();
    }
    private UUID stage05Event(PaymentFixture payment) {
        return fixtures.queryForObject("SELECT e.id FROM billing.provisioning_outbox e JOIN billing.subscription_periods p ON p.subscription_id=e.subscription_id WHERE p.order_id=?",UUID.class,payment.orderId());
    }
    private void stage05Ready(PaymentFixture payment) {
        UUID event=stage05Event(payment);UUID token=fixtures.queryForObject("SELECT billing.claim_provisioning_event(?)",UUID.class,event);
        stage05RecordReadiness(event,token);
        fixtures.queryForObject("SELECT billing.acknowledge_provisioning_readiness(?,?,true,?)",String.class,event,token,UUID.randomUUID());
    }
    private String stage05RecordReadiness(UUID event,UUID token) {
        return stage05RecordReadiness(event,token,UUID.randomUUID());
    }
    private String stage05RecordReadiness(UUID event,UUID token,UUID generation) {
        return fixtures.queryForObject("SELECT billing.record_provisioning_readiness(?,?,true,?,lpad(?,64,'0'),lpad(?,64,'0'),?)",
            String.class,event,token,generation,"a","b",UUID.randomUUID());
    }
    private void cleanupOwnedSubscriptions() {
        if(fixtures==null||account==null)return;
        new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(fixtures.getDataSource())).executeWithoutResult(tx->{
            fixtures.execute("ALTER TABLE billing.subscription_periods DISABLE TRIGGER billing_paid_period_immutable");
            fixtures.execute("ALTER TABLE billing.provisioning_readiness_evidence DISABLE TRIGGER billing_readiness_evidence_immutable");
            try {
                fixtures.update("DELETE FROM billing.provisioning_readiness_evidence WHERE company_id IN (?,?)",companyA,companyB);
                fixtures.update("DELETE FROM billing.provisioning_outbox e USING billing.subscriptions s WHERE e.subscription_id=s.id AND s.company_id IN (?,?)",companyA,companyB);
                fixtures.update("DELETE FROM billing.subscription_periods WHERE company_id IN (?,?)",companyA,companyB);
                fixtures.update("DELETE FROM billing.subscriptions WHERE company_id IN (?,?)",companyA,companyB);
            } finally {
                fixtures.execute("ALTER TABLE billing.provisioning_readiness_evidence ENABLE TRIGGER billing_readiness_evidence_immutable");
                fixtures.execute("ALTER TABLE billing.subscription_periods ENABLE TRIGGER billing_paid_period_immutable");
            }
        });
    }



    @Test
    void stage07HttpPaymentReadinessAndReplayPreserveOnePaidAccessGrant() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);
        String callback=payHereBody(payment.providerOrderReference(),"stage07-unsigned-hint","123.45","LKR","2");
        payHereCallback(callback).andExpect(status().isOk());
        assertThat(authorization.permitsCompany(stage05Grant(owner),companyA,new com.saaserp.erp.platform.authorization.domain.Permission("company.roles.manage"))).isFalse();
        try(var provider=new com.saaserp.erp.platform.billing.infrastructure.payhere.PayHereMerchantHttpFixture(reconciliation,payment.providerOrderReference())) {
            provider.payments(List.of(com.saaserp.erp.platform.billing.infrastructure.payhere.PayHereMerchantHttpFixture.payment(payment.providerOrderReference(),97001)));
            var worker=new com.saaserp.erp.platform.billing.application.PaymentReconciliationWorker(reconciliation,provider.provider());
            assertThat(worker.processPending()).isOne();
            stage05Allocate(owner,payment.orderId()).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("PENDING_READINESS"));
            assertThat(authorization.permitsCompany(stage05Grant(owner),companyA,new com.saaserp.erp.platform.authorization.domain.Permission("company.roles.manage"))).isFalse();
            stage05Ready(payment);
            var original=fixtures.queryForMap("SELECT id,terms,valid_from,valid_until FROM billing.subscription_periods WHERE order_id=?",payment.orderId());
            assertThat(authorization.permitsCompany(stage05Grant(owner),companyA,new com.saaserp.erp.platform.authorization.domain.Permission("company.roles.manage"))).isTrue();
            assertThat(fixtures.queryForObject("SELECT extract(epoch FROM(valid_until-valid_from))::bigint FROM billing.subscription_periods WHERE order_id=?",Long.class,payment.orderId())).isEqualTo(2592000L);
            payHereCallback(callback).andExpect(status().isOk());assertThat(worker.processPending()).isZero();
            payHereCallback(payHereBody(payment.providerOrderReference(),"stage07-second-hint","123.45","LKR","2")).andExpect(status().isOk());
            assertThat(worker.processPending()).isOne();
            stage05Allocate(owner,payment.orderId()).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("ALLOCATED"));
            assertThat(fixtures.queryForMap("SELECT id,terms,valid_from,valid_until FROM billing.subscription_periods WHERE order_id=?",payment.orderId())).isEqualTo(original);
            assertThat(provider.contractValid()).isTrue();assertThat(provider.tokenCalls()).isOne();
        }
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isOne();
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.subscription_periods WHERE order_id=?",Long.class,payment.orderId())).isOne();
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.provisioning_outbox WHERE id=? AND state='ACKNOWLEDGED'",Long.class,stage05Event(payment))).isOne();
        assertThat(fixtures.queryForObject("SELECT entitled FROM platform.auth_companies WHERE id=?",Boolean.class,companyA)).isFalse();
    }

    @Test
    void stage04dCheckoutCallbackHttpRetrievalAndReplayHaveOneFinancialEffect() throws Exception {
        var owner=preparePayHereOwner();
        var schemas=fixtures.queryForList("SELECT nspname FROM pg_catalog.pg_namespace ORDER BY nspname",String.class);
        var payment=createPayHereFixture(owner);
        String callback=payHereBody(payment.providerOrderReference(),"unsigned-callback-hint","123.45","LKR","2");
        payHereCallback(callback.replace("md5sig=","md5sig=0")).andExpect(status().isBadRequest());
        assertPayHereState(owner,payment,"PENDING",0);
        payHereCallback(callback).andExpect(status().isOk());
        assertPayHereState(owner,payment,"UNKNOWN",1);
        try(var provider=new com.saaserp.erp.platform.billing.infrastructure.payhere.PayHereMerchantHttpFixture(reconciliation,payment.providerOrderReference())) {
            provider.payments(List.of(com.saaserp.erp.platform.billing.infrastructure.payhere.PayHereMerchantHttpFixture.payment(payment.providerOrderReference(),91001)));
            var worker=new com.saaserp.erp.platform.billing.application.PaymentReconciliationWorker(reconciliation,provider.provider());
            assertThat(worker.processPending()).isOne();assertOrderState(owner,payment.orderId(),"PAYMENT_VERIFIED");
            payHereCallback(callback).andExpect(status().isOk());assertThat(worker.processPending()).isZero();
            payHereCallback(payHereBody(payment.providerOrderReference(),"another-unsigned-hint","123.45","LKR","2")).andExpect(status().isOk());
            assertThat(worker.processPending()).isOne();assertOrderState(owner,payment.orderId(),"PAYMENT_VERIFIED");
            assertThat(provider.tokenCalls()).isOne();assertThat(provider.searchCalls()).isEqualTo(2);assertThat(provider.contractValid()).isTrue();
        }
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isOne();
        assertThat(fixtures.queryForObject("SELECT provider_transaction_reference FROM billing.payment_transactions WHERE order_id=?",String.class,payment.orderId())).isEqualTo("91001");
        assertThat(fixtures.queryForObject("SELECT entitled FROM platform.auth_companies WHERE id=?",Boolean.class,companyA)).isFalse();
        assertThat(fixtures.queryForList("SELECT nspname FROM pg_catalog.pg_namespace ORDER BY nspname",String.class)).isEqualTo(schemas);
        assertThat(fixtures.queryForList("SELECT records::text FROM billing.payhere_retrieval_evidence WHERE attempt_id=?",String.class,payment.attemptId()))
            .allSatisfy(record->assertThat(record).doesNotContain("private-http@example.invalid","stage04d-synthetic"));
    }

    @Test
    void stage04dHttpFailureTokenExpiryAndUnauthorizedRecoveryPreserveDurableWork() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);
        payHereCallback(payHereBody(payment.providerOrderReference(),"recovery-hint","123.45","LKR","2")).andExpect(status().isOk());
        try(var provider=new com.saaserp.erp.platform.billing.infrastructure.payhere.PayHereMerchantHttpFixture(reconciliation,payment.providerOrderReference())) {
            var worker=new com.saaserp.erp.platform.billing.application.PaymentReconciliationWorker(reconciliation,provider.provider());
            provider.httpStatus(503);assertThat(worker.processPending()).isOne();assertPayHereState(owner,payment,"UNKNOWN",1);
            assertThat(fixtures.queryForObject("SELECT outcome FROM billing.payhere_reconciliation_jobs WHERE attempt_id=?",String.class,payment.attemptId())).isEqualTo("RETRIEVAL_UNAVAILABLE");
            provider.expireToken();provider.httpStatus(401);makeStage04dJobDue(payment);
            assertThat(worker.processPending()).isOne();assertPayHereState(owner,payment,"UNKNOWN",1);
            assertThat(fixtures.queryForObject("SELECT outcome FROM billing.payhere_reconciliation_jobs WHERE attempt_id=?",String.class,payment.attemptId())).isEqualTo("RETRIEVAL_AUTHENTICATION");
            provider.payments(List.of(com.saaserp.erp.platform.billing.infrastructure.payhere.PayHereMerchantHttpFixture.payment(payment.providerOrderReference(),92001)));
            makeStage04dJobDue(payment);assertThat(worker.processPending()).isOne();
            assertOrderState(owner,payment.orderId(),"PAYMENT_VERIFIED");
            assertThat(provider.tokenCalls()).isEqualTo(3);assertThat(provider.searchCalls()).isEqualTo(3);assertThat(provider.contractValid()).isTrue();
        }
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isOne();
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payhere_retrieval_evidence WHERE attempt_id=?",Long.class,payment.attemptId())).isEqualTo(3);
    }

    @Test
    void stage04dHttpMultiplePaymentsRemainReviewableAfterSignedCallback() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);
        payHereCallback(payHereBody(payment.providerOrderReference(),"multiple-hint","123.45","LKR","2")).andExpect(status().isOk());
        try(var provider=new com.saaserp.erp.platform.billing.infrastructure.payhere.PayHereMerchantHttpFixture(reconciliation,payment.providerOrderReference())) {
            provider.payments(List.of(com.saaserp.erp.platform.billing.infrastructure.payhere.PayHereMerchantHttpFixture.payment(payment.providerOrderReference(),93001),
                com.saaserp.erp.platform.billing.infrastructure.payhere.PayHereMerchantHttpFixture.payment(payment.providerOrderReference(),93002)));
            assertThat(new com.saaserp.erp.platform.billing.application.PaymentReconciliationWorker(reconciliation,provider.provider()).processPending()).isOne();
            assertThat(provider.contractValid()).isTrue();
        }
        assertOrderState(owner,payment.orderId(),"PAYMENT_REVIEW");
        assertThat(fixtures.queryForObject("SELECT jsonb_array_length(records) FROM billing.payhere_retrieval_evidence WHERE attempt_id=?",Integer.class,payment.attemptId())).isEqualTo(2);
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isZero();
        assertThat(fixtures.queryForObject("SELECT entitled FROM platform.auth_companies WHERE id=?",Boolean.class,companyA)).isFalse();
    }

    @Test
    void stage04dHttpVerifiedEvidenceRollsBackThenLeaseRecoveryAppliesOnce() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);
        payHereCallback(payHereBody(payment.providerOrderReference(),"rollback-http-hint","123.45","LKR","2")).andExpect(status().isOk());
        try(var provider=new com.saaserp.erp.platform.billing.infrastructure.payhere.PayHereMerchantHttpFixture(reconciliation,payment.providerOrderReference())) {
            provider.payments(List.of(com.saaserp.erp.platform.billing.infrastructure.payhere.PayHereMerchantHttpFixture.payment(payment.providerOrderReference(),94001)));
            var worker=new com.saaserp.erp.platform.billing.application.PaymentReconciliationWorker(reconciliation,provider.provider());
            installPaymentEventAuditFailureHook(payment.orderId());
            assertThatThrownBy(worker::processPending).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertPayHereState(owner,payment,"UNKNOWN",1);
            assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payhere_retrieval_evidence WHERE attempt_id=?",Long.class,payment.attemptId())).isZero();
            removeBillingRollbackHook();
            fixtures.update("UPDATE billing.payhere_reconciliation_jobs SET lease_until=clock_timestamp()-interval '1 second' WHERE attempt_id=?",payment.attemptId());
            assertThat(worker.processPending()).isOne();assertOrderState(owner,payment.orderId(),"PAYMENT_VERIFIED");
            assertThat(provider.tokenCalls()).isOne();assertThat(provider.searchCalls()).isEqualTo(2);assertThat(provider.contractValid()).isTrue();
        }
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isOne();
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.financial_audit_details WHERE order_id=? AND operation='APPLY_PAYMENT_EVENT'",Long.class,payment.orderId())).isOne();
    }

    private void makeStage04dJobDue(PaymentFixture payment) {
        fixtures.update("UPDATE billing.payhere_reconciliation_jobs SET next_at=clock_timestamp()-interval '1 second' WHERE attempt_id=?",payment.attemptId());
    }



    @Test
    void stage04cIndependentRetrievalConfirmsOnceWithoutEntitlementAndKeepsOwnerBoundary() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);
        var claim=claimPayHere(payment);
        assertThat(reconciliation.complete(claim,retrieved(payment,"81001","RECEIVED"))).isEqualTo("PAYMENT_VERIFIED");
        assertOrderState(owner,payment.orderId(),"PAYMENT_VERIFIED");
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isOne();
        assertThat(fixtures.queryForObject("SELECT entitled FROM platform.auth_companies WHERE id=?",Boolean.class,companyA)).isFalse();
        payHereCallback(payHereBody(payment.providerOrderReference(),"unsigned-unrelated-id","123.45","LKR","2")).andExpect(status().isOk());
        assertThat(reconciliation.complete(claimPayHere(payment),retrieved(payment,"81001","RECEIVED"))).isEqualTo("ALREADY_VERIFIED");
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isOne();
        billingFixtureOrder=seedBillingOrder(companyB,false);
        mvc.perform(request(get("/api/v1/billing/orders/"+billingFixtureOrder+"/payment-attempts/"+payment.attemptId()),A)
            .cookie(owner.cookie()).header("Origin","https://"+A)).andExpect(status().isNotFound());
    }

    @Test
    void stage04cMultiplePaymentsRetainEveryRecordWithoutChoosingCapture() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);
        var records=List.of(retrieved(payment,"82001","RECEIVED").transactions().getFirst(),retrieved(payment,"82002","RECEIVED").transactions().getFirst());
        assertThat(reconciliation.complete(claimPayHere(payment),new com.saaserp.erp.platform.billing.application.PaymentRetrieval.Result("1000000","SANDBOX","FOUND",records)))
            .isEqualTo("MULTIPLE_OR_MISSING_PAYMENTS");
        assertOrderState(owner,payment.orderId(),"PAYMENT_REVIEW");
        assertThat(fixtures.queryForObject("SELECT jsonb_array_length(records) FROM billing.payhere_retrieval_evidence WHERE attempt_id=?",Integer.class,payment.attemptId())).isEqualTo(2);
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isZero();
    }

    @Test
    void stage04cRefundsAndChargebacksPreserveOriginalCaptureAndCustomerAccess() throws Exception {
        var owner=preparePayHereOwner();
        int id=83000;
        for(String state:List.of("REFUND REQUESTED","REFUND PROCESSING","REFUNDED","CHARGEBACKED")) {
            var payment=createPayHereFixture(owner);String transaction=Integer.toString(++id);
            assertThat(reconciliation.complete(claimPayHere(payment),retrieved(payment,transaction,"RECEIVED"))).isEqualTo("PAYMENT_VERIFIED");
            payHereCallback(payHereBody(payment.providerOrderReference(),"refund-hint-"+id,"123.45","LKR","-3")).andExpect(status().isOk());
            assertThat(reconciliation.complete(claimPayHere(payment),retrieved(payment,transaction,state))).isEqualTo("REFUND_OR_CHARGEBACK");
            assertOrderState(owner,payment.orderId(),"PAYMENT_REVIEW");
            assertThat(fixtures.queryForObject("SELECT state FROM billing.payment_attempts WHERE id=?",String.class,payment.attemptId())).isEqualTo("SUCCEEDED");
            assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isOne();
        }
        assertThat(fixtures.queryForObject("SELECT entitled FROM platform.auth_companies WHERE id=?",Boolean.class,companyA)).isFalse();
    }

    @Test
    void stage04cMissingPendingAndUnavailableEvidenceRetryWithBoundedBackoff() throws Exception {
        var owner=preparePayHereOwner();
        for(String outcome:List.of("PENDING","NOT_FOUND","AUTHENTICATION","RATE_LIMITED","UNAVAILABLE","MALFORMED")) {
            var payment=createPayHereFixture(owner);
            var result=new com.saaserp.erp.platform.billing.application.PaymentRetrieval.Result("1000000","SANDBOX",outcome,List.of());
            for(int attempt=1;attempt<=5;attempt++) {
                assertThat(reconciliation.complete(claimPayHere(payment),result)).isEqualTo("RETRIEVAL_"+outcome);
                assertThat(fixtures.queryForObject("SELECT next_at>clock_timestamp() FROM billing.payhere_reconciliation_jobs WHERE attempt_id=?",Boolean.class,payment.attemptId())).isTrue();
                fixtures.update("UPDATE billing.payhere_reconciliation_jobs SET next_at=clock_timestamp()-interval '1 second' WHERE attempt_id=?",payment.attemptId());
            }
            assertThat(fixtures.queryForObject("SELECT state FROM billing.payhere_reconciliation_jobs WHERE attempt_id=?",String.class,payment.attemptId())).isEqualTo("REVIEW");
            assertThat(fixtures.queryForObject("SELECT state FROM billing.payment_attempts WHERE id=?",String.class,payment.attemptId())).isEqualTo("UNKNOWN");
            assertOrderState(owner,payment.orderId(),"PENDING_PAYMENT");
        }
        assertThat(reconciliation.claim(UUID.randomUUID(),"1000000")).isEmpty();
    }

    @Test
    void stage04cIdentityTermsAccountAndEnvironmentMismatchCannotConfirm() throws Exception {
        var owner=preparePayHereOwner();
        for(String mismatch:List.of("order","amount","currency")) {
            var payment=createPayHereFixture(owner);
            var tx=new com.saaserp.erp.platform.billing.application.PaymentRetrieval.Transaction("8400"+mismatch.length(),
                mismatch.equals("order")?"ph-"+UUID.randomUUID():payment.providerOrderReference(),
                new java.math.BigDecimal(mismatch.equals("amount")?"123.46":"123.45"),mismatch.equals("currency")?"USD":"LKR","RECEIVED");
            reconciliation.complete(claimPayHere(payment),new com.saaserp.erp.platform.billing.application.PaymentRetrieval.Result("1000000","SANDBOX","FOUND",List.of(tx)));
            assertOrderState(owner,payment.orderId(),"PAYMENT_REVIEW");
            assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isZero();
        }
        var payment=createPayHereFixture(owner);var claim=claimPayHere(payment);
        for(var invalid:List.of(new com.saaserp.erp.platform.billing.application.PaymentRetrieval.Result("1000001","SANDBOX","FOUND",retrieved(payment,"84001","RECEIVED").transactions()),
                new com.saaserp.erp.platform.billing.application.PaymentRetrieval.Result("1000000","LIVE","FOUND",retrieved(payment,"84001","RECEIVED").transactions()))) {
            assertThatThrownBy(()->reconciliation.complete(claim,invalid)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        }
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payhere_retrieval_evidence WHERE attempt_id=?",Long.class,payment.attemptId())).isZero();
    }

    @Test
    void stage04cConcurrentClaimsLeaseRecoveryAndNotificationGenerationPreventStaleCapture() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);
        var start=new java.util.concurrent.CountDownLatch(1);
        List<java.util.Optional<com.saaserp.erp.platform.billing.application.PaymentReconciliationRepository.Claim>> claims;
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var a=pool.submit(()->{start.await();return reconciliation.claim(UUID.randomUUID(),"1000000");});
            var b=pool.submit(()->{start.await();return reconciliation.claim(UUID.randomUUID(),"1000000");});start.countDown();
            claims=List.of(a.get(15,java.util.concurrent.TimeUnit.SECONDS),b.get(15,java.util.concurrent.TimeUnit.SECONDS));
        }
        assertThat(claims.stream().filter(Optional::isPresent).count()).isOne();
        var old=claims.stream().flatMap(Optional::stream).findFirst().orElseThrow();
        fixtures.update("UPDATE billing.payhere_reconciliation_jobs SET lease_until=clock_timestamp()-interval '1 second' WHERE attempt_id=?",payment.attemptId());
        var current=claimPayHere(payment);
        assertThatThrownBy(()->reconciliation.complete(old,retrieved(payment,"85001","RECEIVED"))).isInstanceOf(org.springframework.dao.DataAccessException.class);
        payHereCallback(payHereBody(payment.providerOrderReference(),"during-http","123.45","LKR","2")).andExpect(status().isOk());
        assertThat(reconciliation.complete(current,retrieved(payment,"85001","RECEIVED"))).isEqualTo("NEW_NOTIFICATION");
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isZero();
        fixtures.update("UPDATE billing.payhere_reconciliation_jobs SET next_at=clock_timestamp()-interval '1 second' WHERE attempt_id=?",payment.attemptId());
        assertThat(reconciliation.complete(claimPayHere(payment),retrieved(payment,"85001","RECEIVED"))).isEqualTo("PAYMENT_VERIFIED");
    }

    @Test
    void stage04cLatePaymentsAndReusedTransactionIdentityRemainReviewable() throws Exception {
        var owner=preparePayHereOwner();var first=createPayHereFixture(owner);
        assertThat(reconciliation.complete(claimPayHere(first),retrieved(first,"86001","RECEIVED"))).isEqualTo("PAYMENT_VERIFIED");
        var second=createPayHereFixture(owner);
        assertThat(reconciliation.complete(claimPayHere(second),retrieved(second,"86001","RECEIVED"))).isEqualTo("TRANSACTION_REFERENCE_CONFLICT");
        assertOrderState(owner,second.orderId(),"PAYMENT_REVIEW");
        var late=createPayHereFixture(owner);
        fixtures.update("UPDATE billing.orders SET created_at=clock_timestamp()-interval '2 hours',expires_at=clock_timestamp()-interval '1 second' WHERE id=?",late.orderId());
        assertThat(reconciliation.complete(claimPayHere(late),retrieved(late,"86002","RECEIVED"))).isEqualTo("LATE_OR_REVIEW_PAYMENT");
        assertOrderState(owner,late.orderId(),"PAYMENT_REVIEW");
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,late.orderId())).isOne();
    }

    @Test
    void stage04cAuditFailureRollsBackEvidenceCaptureStateAndCompletion() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);var claim=claimPayHere(payment);
        installPaymentEventAuditFailureHook(payment.orderId());
        fixtures.execute("CREATE OR REPLACE FUNCTION billing."+rollbackFunctionName+"() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$ BEGIN IF NEW.order_id='"+payment.orderId()+"'::uuid AND NEW.operation='APPLY_PAYMENT_EVENT' THEN RAISE EXCEPTION USING ERRCODE='P0001',MESSAGE='Synthetic reconciliation audit failure'; END IF; RETURN NEW; END; $$");
        assertThatThrownBy(()->reconciliation.complete(claim,retrieved(payment,"87001","RECEIVED"))).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payhere_retrieval_evidence WHERE attempt_id=?",Long.class,payment.attemptId())).isZero();
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isZero();
        assertOrderState(owner,payment.orderId(),"PENDING_PAYMENT");
        assertThat(fixtures.queryForObject("SELECT state FROM billing.payhere_reconciliation_jobs WHERE attempt_id=?",String.class,payment.attemptId())).isEqualTo("PROCESSING");
        removeBillingRollbackHook();
        assertThat(reconciliation.complete(claim,retrieved(payment,"87001","RECEIVED"))).isEqualTo("PAYMENT_VERIFIED");
    }

    @Test
    void stage04cSharedMerchantBudgetAllowsAtMostTwentyConcurrentRequests() throws Exception {
        String merchant="9"+Long.toUnsignedString(UUID.randomUUID().getLeastSignificantBits()).substring(0,12);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(8)) {
            var results=pool.invokeAll(java.util.stream.IntStream.range(0,24).<java.util.concurrent.Callable<Boolean>>mapToObj(i->()->reconciliation.acquireMerchantRequest(merchant)).toList());
            int granted=0;for(var result:results)if(result.get(10,java.util.concurrent.TimeUnit.SECONDS))granted++;
            assertThat(granted).isEqualTo(20);
            assertThat(reconciliation.acquireMerchantRequest(merchant)).isFalse();
            fixtures.update("UPDATE billing.payhere_merchant_requests SET requested_at=clock_timestamp()-interval '11 seconds' WHERE merchant_id=?",merchant);
            assertThat(reconciliation.acquireMerchantRequest(merchant)).isTrue();
        } finally {fixtures.update("DELETE FROM billing.payhere_merchant_requests WHERE merchant_id=?",merchant);}
    }

    @Test
    void stage04cWorkerRetrievesOutsideDatabaseTransaction() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);
        var provider=new com.saaserp.erp.platform.billing.application.PaymentRetrieval() {
            public String merchantId(){return "1000000";}
            public Result retrieve(String reference) {
                assertThat(reference).isEqualTo(payment.providerOrderReference());
                assertThat(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                assertThat(fixtures.queryForObject("SELECT state FROM billing.payhere_reconciliation_jobs WHERE attempt_id=?",String.class,payment.attemptId())).isEqualTo("PROCESSING");
                return retrieved(payment,"88001","RECEIVED");
            }
        };
        assertThat(new com.saaserp.erp.platform.billing.application.PaymentReconciliationWorker(reconciliation,provider).processPending()).isOne();
        assertOrderState(owner,payment.orderId(),"PAYMENT_VERIFIED");
    }

    @Test
    void stage04cConcurrentCompletionHasOneCaptureAndRejectsStaleReplay() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);var claim=claimPayHere(payment);
        var start=new java.util.concurrent.CountDownLatch(1);
        List<String> outcomes;
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<String> complete=()->{
                start.await();
                try{return reconciliation.complete(claim,retrieved(payment,"89001","RECEIVED"));}
                catch(org.springframework.dao.DataAccessException stale){return "STALE";}
            };
            var a=pool.submit(complete);var b=pool.submit(complete);start.countDown();
            outcomes=List.of(a.get(15,java.util.concurrent.TimeUnit.SECONDS),b.get(15,java.util.concurrent.TimeUnit.SECONDS));
        }
        assertThat(outcomes).containsExactlyInAnyOrder("PAYMENT_VERIFIED","STALE");
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isOne();
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payhere_retrieval_evidence WHERE attempt_id=?",Long.class,payment.attemptId())).isOne();
        assertOrderState(owner,payment.orderId(),"PAYMENT_VERIFIED");
    }

    private com.saaserp.erp.platform.billing.application.PaymentReconciliationRepository.Claim claimPayHere(PaymentFixture payment) {
        var claim=reconciliation.claim(UUID.randomUUID(),"1000000").orElseThrow();
        assertThat(claim.attemptId()).isEqualTo(payment.attemptId());return claim;
    }
    private com.saaserp.erp.platform.billing.application.PaymentRetrieval.Result retrieved(PaymentFixture payment,String id,String status) {
        return new com.saaserp.erp.platform.billing.application.PaymentRetrieval.Result("1000000","SANDBOX","FOUND",List.of(
            new com.saaserp.erp.platform.billing.application.PaymentRetrieval.Transaction(id,payment.providerOrderReference(),new java.math.BigDecimal("123.45"),"LKR",status)));
    }

    @Test
    void stage04bCheckoutUsesServerTermsAndIdempotentOwnerBoundAttempt() throws Exception {
        var owner=preparePayHereOwner();
        UUID version=billingFixturePlanVersion;
        UUID order=createPayHereOrder(owner,version);
        var first=payHereCheckout(owner,order,"payhere-checkout-key-123456")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.attempt.provider").value("PAYHERE"))
            .andExpect(jsonPath("$.attempt.state").value("PENDING"))
            .andExpect(jsonPath("$.fields.amount").value("123.45"))
            .andExpect(jsonPath("$.fields.currency").value("LKR"))
            .andExpect(jsonPath("$.action").value("https://sandbox.payhere.lk/pay/checkout")).andReturn();
        var body=json.readTree(first.getResponse().getContentAsString());
        assertThat(body.path("fields").size()).isEqualTo(16);
        assertThat(first.getResponse().getContentAsString()).doesNotContain(PAYHERE_TEST_SECRET,"merchant_secret","custom_1");
        var retry=payHereCheckout(owner,order,"payhere-checkout-key-123456").andExpect(status().isCreated()).andReturn();
        assertThat(json.readTree(retry.getResponse().getContentAsString()).path("attempt").path("id").asText())
            .isEqualTo(body.path("attempt").path("id").asText());
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_attempts WHERE order_id=?",
            Long.class,order)).isEqualTo(1L);
        payHereCheckout(owner,order,"different-unresolved-key-123456").andExpect(status().isConflict());
        billingFixtureOrder=seedBillingOrder(companyB,false);
        payHereCheckout(owner,billingFixtureOrder,"cross-company-checkout-123456").andExpect(status().isNotFound());
        mvc.perform(request(post("/api/v1/billing/orders/"+order+"/checkout"),A).cookie(owner.cookie())
                .header("Origin","https://"+A).header("Idempotency-Key","csrf-required-key-123456")
                .contentType("application/json").content(json.writeValueAsString(payHereContact())))
            .andExpect(status().isForbidden());
        var forged=new HashMap<String,Object>(payHereContact());forged.put("amount",1);
        mvc.perform(request(post("/api/v1/billing/orders/"+order+"/checkout"),A).cookie(owner.cookie())
                .header("Origin","https://"+A).header("X-CSRF-TOKEN",owner.csrf())
                .header("Idempotency-Key","forged-price-key-123456").contentType("application/json")
                .content(json.writeValueAsString(forged))).andExpect(status().isBadRequest());
        String reference=body.path("fields").path("order_id").asText();
        payHereCallback(payHereBody(reference,"checkout-retry-payment","123.45","LKR","2"))
            .andExpect(status().isOk());
        payHereCheckout(owner,order,"payhere-checkout-key-123456").andExpect(status().isConflict());
        UUID expiredOrder=createPayHereOrder(owner,version);
        var expiring=payHereCheckout(owner,expiredOrder,"expired-form-key-123456").andExpect(status().isCreated()).andReturn();
        UUID expiredAttempt=UUID.fromString(json.readTree(expiring.getResponse().getContentAsString()).path("attempt").path("id").asText());
        fixtures.update("UPDATE billing.payment_attempts SET created_at=clock_timestamp()-interval '30 minutes',expires_at=clock_timestamp()-interval '1 second' WHERE id=?",expiredAttempt);
        payHereCheckout(owner,expiredOrder,"expired-form-key-123456").andExpect(status().isConflict());
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_attempts WHERE order_id=?",Long.class,expiredOrder)).isEqualTo(1L);
    }

    @Test
    void stage04bValidDuplicateCallbacksRemainUnresolvedAndNonEntitling() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);
        String body=payHereBody(payment.providerOrderReference(),"provider-payment-1","123.45","LKR","2");
        payHereCallback(body).andExpect(status().isOk()).andExpect(header().doesNotExist("Set-Cookie"));
        assertPayHereState(owner,payment,"UNKNOWN",1);
        long version=fixtures.queryForObject("SELECT version FROM billing.payment_attempts WHERE id=?",Long.class,payment.attemptId());
        payHereCallback(body).andExpect(status().isOk());
        payHereCallback(body+"&custom_1=other-company&custom_2=activate").andExpect(status().isOk());
        assertPayHereState(owner,payment,"UNKNOWN",1);
        assertThat(fixtures.queryForObject("SELECT version FROM billing.payment_attempts WHERE id=?",Long.class,payment.attemptId()))
            .isEqualTo(version);
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.financial_audit_details WHERE order_id=? AND operation='PAYMENT_EVENT_RECONCILE'",
            Long.class,payment.orderId())).isEqualTo(1L);
        payHereCallback(payHereBody(payment.providerOrderReference(),"tampered-unsigned-id","123.45","LKR","2"))
            .andExpect(status().isOk());
        assertPayHereState(owner,payment,"REVIEW",2);
        assertThat(fixtures.queryForObject("SELECT entitled FROM platform.auth_companies WHERE id=?",Boolean.class,companyA)).isFalse();
    }

    @Test
    void stage04bAllDocumentedStatusesAreSafeWithoutTransactionIdentityProof() throws Exception {
        var owner=preparePayHereOwner();
        for(String code:List.of("0","2","-1","-2","-3")) {
            var payment=createPayHereFixture(owner);
            payHereCallback(payHereBody(payment.providerOrderReference(),"status-payment-"+code,"123.45","LKR",code))
                .andExpect(status().isOk());
            assertPayHereState(owner,payment,"0".equals(code)?"PENDING":"-3".equals(code)?"REVIEW":"UNKNOWN",1);
        }
        assertThat(fixtures.queryForObject("SELECT entitled FROM platform.auth_companies WHERE id=?",Boolean.class,companyA)).isFalse();
    }

    @Test
    void stage04bSignedMismatchesInvalidSignaturesAndAmbiguousFormsCannotMutatePayments() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);
        String valid=payHereBody(payment.providerOrderReference(),"mismatch-payment","123.45","LKR","2");
        payHereCallback(valid.replace("md5sig=","md5sig=0")).andExpect(status().isBadRequest());
        payHereCallback(payHereBody(payment.providerOrderReference(),"mismatch-payment","123.46","LKR","2"))
            .andExpect(status().isBadRequest());
        payHereCallback(payHereBody(payment.providerOrderReference(),"mismatch-payment","123.45","USD","2"))
            .andExpect(status().isBadRequest());
        payHereCallback(valid.replace("merchant_id=1000000","merchant_id=1000001")).andExpect(status().isBadRequest());
        payHereCallback(payHereBody("ph-"+UUID.randomUUID(),"unknown-payment","123.45","LKR","2"))
            .andExpect(status().isNotFound());
        payHereCallback(valid+"&amount=%FF").andExpect(status().isBadRequest());
        payHereCallback(valid+"&merchant_id=1000000").andExpect(status().isBadRequest());
        payHereCallback(valid.replace("payment_id=mismatch-payment&","")).andExpect(status().isBadRequest());
        assertPayHereState(owner,payment,"PENDING",0);
    }

    @Test
    void stage04bCallbackExceptionIsExactHostMethodTypeAndBodyBounded() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);
        String body=payHereBody(payment.providerOrderReference(),"boundary-payment","123.45","LKR","2");
        mvc.perform(callbackRequest(body).header("Origin","https://evil.test")).andExpect(status().isForbidden());
        mvc.perform(request(post(com.saaserp.erp.platform.billing.application.HostedPaymentProvider.NOTIFY_PATH),A)
                .contentType("application/x-www-form-urlencoded").content(body)).andExpect(status().isForbidden());
        mvc.perform(callbackRequest(body).secure(false)).andExpect(status().isForbidden());
        mvc.perform(callbackRequest(body).header("Cookie","unexpected=value")).andExpect(status().isBadRequest());
        mvc.perform(callbackRequest(body).header("Authorization","Bearer untrusted")).andExpect(status().isBadRequest());
        mvc.perform(callbackRequest(body).queryParam("payment_id","other")).andExpect(status().isBadRequest());
        mvc.perform(callbackRequest(body).contentType("application/json")).andExpect(status().isUnsupportedMediaType());
        mvc.perform(callbackRequest("x="+"a".repeat(16_384))).andExpect(status().isPayloadTooLarge());
        mvc.perform(request(post(com.saaserp.erp.platform.billing.application.HostedPaymentProvider.NOTIFY_PATH+"/"),A)
                .cookie(owner.cookie()).header("Origin","https://"+A).contentType("application/x-www-form-urlencoded").content(body))
            .andExpect(status().isForbidden());
        mvc.perform(request(get(com.saaserp.erp.platform.billing.application.HostedPaymentProvider.NOTIFY_PATH),A))
            .andExpect(status().isUnauthorized());
        for(var method:List.of(org.springframework.http.HttpMethod.PUT,org.springframework.http.HttpMethod.PATCH,
                org.springframework.http.HttpMethod.DELETE)) {
            mvc.perform(request(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request(method,
                    com.saaserp.erp.platform.billing.application.HostedPaymentProvider.NOTIFY_PATH),A)
                .contentType("application/x-www-form-urlencoded").content(body)).andExpect(status().isForbidden());
        }
        assertPayHereState(owner,payment,"PENDING",0);
        assertThat(TenantContextHolder.current()).isEmpty();
    }

    @Test
    void stage04bConcurrentCheckoutAndCallbackHaveOnePersistedOutcome() throws Exception {
        var owner=preparePayHereOwner();UUID order=createPayHereOrder(owner,billingFixturePlanVersion);
        var ready=new java.util.concurrent.CountDownLatch(2);var start=new java.util.concurrent.CountDownLatch(1);
        List<MvcResult> results;
        try(var workers=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var a=workers.submit(()->{ready.countDown();start.await();return payHereCheckout(owner,order,"concurrent-hosted-key-123456").andReturn();});
            var b=workers.submit(()->{ready.countDown();start.await();return payHereCheckout(owner,order,"concurrent-hosted-key-123456").andReturn();});
            assertThat(ready.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();start.countDown();
            results=List.of(a.get(20,java.util.concurrent.TimeUnit.SECONDS),b.get(20,java.util.concurrent.TimeUnit.SECONDS));
        }
        assertThat(results).allSatisfy(r->assertThat(r.getResponse().getStatus()).isEqualTo(201));
        var first=json.readTree(results.getFirst().getResponse().getContentAsString());
        assertThat(json.readTree(results.getLast().getResponse().getContentAsString()).path("attempt").path("id").asText())
            .isEqualTo(first.path("attempt").path("id").asText());
        var payment=new PaymentFixture(order,UUID.fromString(first.path("attempt").path("id").asText()),first.path("fields").path("order_id").asText());
        String body=payHereBody(payment.providerOrderReference(),"concurrent-provider-payment","123.45","LKR","2");
        var receiptReady=new java.util.concurrent.CountDownLatch(2);var receiptStart=new java.util.concurrent.CountDownLatch(1);
        try(var workers=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var a=workers.submit(()->{receiptReady.countDown();receiptStart.await();return payHereCallback(body).andReturn();});
            var b=workers.submit(()->{receiptReady.countDown();receiptStart.await();return payHereCallback(body).andReturn();});
            assertThat(receiptReady.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();receiptStart.countDown();
            assertThat(a.get(20,java.util.concurrent.TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(200);
            assertThat(b.get(20,java.util.concurrent.TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(200);
        }
        assertPayHereState(owner,payment,"UNKNOWN",1);
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_attempts WHERE order_id=?",Long.class,order)).isEqualTo(1L);
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.financial_audit_details WHERE order_id=? AND operation='PAYMENT_EVENT_RECONCILE'",Long.class,order)).isEqualTo(1L);
    }

    @Test
    void stage04bUnsignedPaymentReferenceCannotBeAllocatedAcrossAttempts() throws Exception {
        var owner=preparePayHereOwner();var first=createPayHereFixture(owner);var second=createPayHereFixture(owner);
        payHereCallback(payHereBody(first.providerOrderReference(),"same-unsigned-reference","123.45","LKR","2")).andExpect(status().isOk());
        payHereCallback(payHereBody(second.providerOrderReference(),"same-unsigned-reference","123.45","LKR","2")).andExpect(status().isOk());
        assertPayHereState(owner,first,"UNKNOWN",1);assertPayHereState(owner,second,"REVIEW",1);
        assertThat(fixtures.queryForObject("SELECT outcome_code FROM billing.payhere_notification_receipts WHERE attempt_id=?",
            String.class,second.attemptId())).isEqualTo("UNSIGNED_PAYMENT_REFERENCE_CONFLICT");
        billingFixtureOrder=seedBillingOrder(companyB,false);
        mvc.perform(request(get("/api/v1/billing/orders/"+billingFixtureOrder+"/payment-attempts/"+first.attemptId()),A)
                .cookie(owner.cookie()).header("Origin","https://"+A)).andExpect(status().isNotFound());
    }

    @Test
    void stage04bLateAndOutOfOrderCallbacksCannotVerifyOrDowngradeOrders() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);
        payHereCallback(payHereBody(payment.providerOrderReference(),"ordered-payment","123.45","LKR","2")).andExpect(status().isOk());
        payHereCallback(payHereBody(payment.providerOrderReference(),"ordered-payment","123.45","LKR","0")).andExpect(status().isOk());
        assertPayHereState(owner,payment,"UNKNOWN",2);
        payHereCallback(payHereBody(payment.providerOrderReference(),"ordered-payment","123.45","LKR","-2")).andExpect(status().isOk());
        assertPayHereState(owner,payment,"REVIEW",3);
        var expired=createPayHereFixture(owner);
        fixtures.update("UPDATE billing.orders SET created_at=clock_timestamp()-interval '2 hours',expires_at=clock_timestamp()-interval '1 second' WHERE id=?",expired.orderId());
        payHereCallback(payHereBody(expired.providerOrderReference(),"late-payment","123.45","LKR","2")).andExpect(status().isOk());
        assertPayHereState(owner,expired,"REVIEW",1);
    }

    @Test
    void stage04bAuditFailureRollsBackReceiptStateAndAuditThenRetrySucceeds() throws Exception {
        var owner=preparePayHereOwner();var payment=createPayHereFixture(owner);
        installPaymentEventAuditFailureHook(payment.orderId());
        // Reuse the existing migrator-only synthetic audit hook, targeting this callback operation.
        fixtures.execute("CREATE OR REPLACE FUNCTION billing."+rollbackFunctionName+"() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$ BEGIN IF NEW.order_id='"+payment.orderId()+"'::uuid AND NEW.operation='PAYMENT_EVENT_RECONCILE' THEN RAISE EXCEPTION USING ERRCODE='P0001',MESSAGE='Synthetic payment persistence failure'; END IF; RETURN NEW; END; $$");
        String body=payHereBody(payment.providerOrderReference(),"rollback-payment","123.45","LKR","2");
        long auditBefore=fixtures.queryForObject("SELECT count(*) FROM platform.security_audit_events WHERE target_id=? AND action='BILLING_PAYMENT_RECONCILIATION_REQUIRED'",Long.class,payment.attemptId().toString());
        payHereCallback(body).andExpect(status().isServiceUnavailable());
        assertPayHereState(owner,payment,"PENDING",0);
        assertThat(fixtures.queryForObject("SELECT count(*) FROM platform.security_audit_events WHERE target_id=? AND action='BILLING_PAYMENT_RECONCILIATION_REQUIRED'",Long.class,payment.attemptId().toString())).isEqualTo(auditBefore);
        removeBillingRollbackHook();
        payHereCallback(body).andExpect(status().isOk());assertPayHereState(owner,payment,"UNKNOWN",1);
    }

    private BrowserAuthentication preparePayHereOwner() throws Exception {
        prepareBillingCatalogueFixture(12345,7);
        fixtures.update("""
            INSERT INTO platform.company_profiles(company_id,business_name,contact_email,address_line1,
                city,country_code,currency_code,timezone,subdomain,administrative_status,selected_product_id)
            VALUES(?,'Authentication billing fixture',?,'1 Test Street','Colombo','LK','LKR',
                'Asia/Colombo',?,'ACTIVE',?)
            """,companyA,email,"authbilling-"+companyA.toString().replace("-",""),billingProductId);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",account,companyA);
        fixtures.update("UPDATE platform.auth_companies SET entitled=false WHERE id=?",companyA);
        return authenticateOwner();
    }
    private UUID createPayHereOrder(BrowserAuthentication owner,UUID version) throws Exception {
        var created=createBillingOrder(owner,version,"hosted-order-"+UUID.randomUUID()).andExpect(status().isCreated()).andReturn();
        UUID id=UUID.fromString(json.readTree(created.getResponse().getContentAsString()).path("id").asText());
        ownedBillingOrders.add(id);return id;
    }
    private Map<String,Object> payHereContact() {
        return Map.of("firstName","Test","lastName","Owner","email","owner@example.invalid","phone","+94112345678",
            "address","Synthetic address","city","Colombo","country","Sri Lanka");
    }
    private ResultActions payHereCheckout(BrowserAuthentication owner,UUID order,String key) throws Exception {
        return mvc.perform(request(post("/api/v1/billing/orders/"+order+"/checkout"),A).cookie(owner.cookie())
            .header("Origin","https://"+A).header("X-CSRF-TOKEN",owner.csrf()).header("Idempotency-Key",key)
            .contentType("application/json").content(json.writeValueAsString(payHereContact())));
    }
    private PaymentFixture createPayHereFixture(BrowserAuthentication owner) throws Exception {
        UUID order=createPayHereOrder(owner,billingFixturePlanVersion);
        var result=payHereCheckout(owner,order,"hosted-key-"+UUID.randomUUID()).andExpect(status().isCreated()).andReturn();
        var body=json.readTree(result.getResponse().getContentAsString());
        return new PaymentFixture(order,UUID.fromString(body.path("attempt").path("id").asText()),body.path("fields").path("order_id").asText());
    }
    private String payHereBody(String reference,String payment,String amount,String currency,String code) {
        String inner=HexFormat.of().withUpperCase().formatHex(md5PayHere(PAYHERE_TEST_SECRET));
        String signature=HexFormat.of().withUpperCase().formatHex(md5PayHere("1000000"+reference+amount+currency+code+inner));
        return "merchant_id=1000000&order_id="+reference+"&payment_id="+payment+"&payhere_amount="+amount
            +"&payhere_currency="+currency+"&status_code="+code+"&md5sig="+signature;
    }
    private static byte[] md5PayHere(String value) {
        try { return MessageDigest.getInstance("MD5").digest(value.getBytes(StandardCharsets.UTF_8)); }
        catch(java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    private MockHttpServletRequestBuilder callbackRequest(String body) {
        return request(post(com.saaserp.erp.platform.billing.application.HostedPaymentProvider.NOTIFY_PATH),PAYHERE_CALLBACK_HOST)
            .contentType("application/x-www-form-urlencoded").content(body);
    }
    private ResultActions payHereCallback(String body) throws Exception { return mvc.perform(callbackRequest(body)); }
    private void assertPayHereState(BrowserAuthentication owner,PaymentFixture payment,String state,long receipts) throws Exception {
        assertThat(fixtures.queryForObject("SELECT state FROM billing.payment_attempts WHERE id=?",String.class,payment.attemptId())).isEqualTo(state);
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payhere_notification_receipts WHERE attempt_id=?",Long.class,payment.attemptId())).isEqualTo(receipts);
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",Long.class,payment.orderId())).isZero();
        assertOrderState(owner,payment.orderId(),"PENDING_PAYMENT");
    }

    @Test
    void stage04aPaymentClaimLimitRemainsBoundedAcrossRepeatedConcurrentWorkers() throws Exception {
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        PaymentFixture payment=createPaymentFixture(authenticated,planVersion,"bounded-claims");
        for(int i=0;i<16;i++) {
            var event=signPaymentEvent("bounded-claim-"+i+"-"+RUN,
                payment.providerOrderReference(),null,new java.math.BigDecimal("123.45"),"LKR","PENDING");
            paymentEvents.accept(event.payload(),event.keyId(),event.issuedAt(),event.signature());
        }
        Set<UUID> receiptIds=new HashSet<>();
        Set<UUID> workerIds=new HashSet<>();
        try(var workers=java.util.concurrent.Executors.newFixedThreadPool(4)) {
            for(int round=0;round<4;round++) {
                var ready=new java.util.concurrent.CountDownLatch(4);
                var start=new java.util.concurrent.CountDownLatch(1);
                var claims=new ArrayList<java.util.concurrent.Future<List<PaymentEventRepository.ClaimedEvent>>>();
                for(int i=0;i<4;i++) {
                    UUID workerId=UUID.randomUUID();
                    workerIds.add(workerId);
                    claims.add(workers.submit(()->{
                        ready.countDown();
                        if(!start.await(10,java.util.concurrent.TimeUnit.SECONDS))
                            throw new IllegalStateException("Bounded claim start timed out");
                        return paymentEventRepository.claim(workerId,1);
                    }));
                }
                assertThat(ready.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                start.countDown();
                for(var claim:claims) {
                    var events=claim.get(20,java.util.concurrent.TimeUnit.SECONDS);
                    assertThat(events).singleElement().satisfies(event->{
                        assertThat(event.providerOrderReference()).isEqualTo(payment.providerOrderReference());
                        assertThat(receiptIds.add(event.receiptId())).isTrue();
                    });
                }
            }
        }
        assertThat(receiptIds).hasSize(16);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.payment_event_receipts
            WHERE attempt_id=? AND processing_state='PROCESSING' AND claim_count=1
            """,Long.class,payment.attemptId())).isEqualTo(16L);
        assertThat(fixtures.queryForList("""
            SELECT lease_owner FROM billing.payment_event_receipts WHERE attempt_id=?
            """,UUID.class,payment.attemptId())).containsExactlyInAnyOrderElementsOf(workerIds);
        assertThat(paymentEventRepository.claim(UUID.randomUUID(),1)).isEmpty();
        assertThat(billingPayments.getAttempt(ownerGrant(authenticated),companyA,
            payment.orderId(),payment.attemptId()).state().name()).isEqualTo("PENDING");
        assertOrderState(authenticated,payment.orderId(),"PENDING_PAYMENT");
        assertThat(fixtures.queryForObject("SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",
            Long.class,payment.orderId())).isZero();
    }

    @Test
    void stage03ConcurrentDifferentEventIdsForSameSuccessfulTransactionApplyOnlyOnce() throws Exception {
        assertSameSuccessfulTransactionAppliesOnce(true);
    }

    private void assertSameSuccessfulTransactionAppliesOnce(boolean concurrent) throws Exception {
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        fixtures.update("UPDATE platform.auth_companies SET entitled=false WHERE id=?",companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        PaymentFixture payment=createPaymentFixture(authenticated,planVersion,
            concurrent?"concurrent-same-transaction":"same-transaction");
        billingFixtureOrder=seedBillingOrder(companyB,false);
        var otherOrderBefore=fixtures.queryForMap(
            "SELECT state,version FROM billing.orders WHERE id=?",billingFixtureOrder);
        var attemptBefore=billingPayments.getAttempt(ownerGrant(authenticated),companyA,
            payment.orderId(),payment.attemptId());
        long orderVersionBefore=fixtures.queryForObject(
            "SELECT version FROM billing.orders WHERE id=?",Long.class,payment.orderId());
        long notificationsBefore=fixtures.queryForObject("""
            SELECT count(*) FROM platform.notification_deliveries
            WHERE company_id=? AND template_parameters->>'orderId'=?
            """,Long.class,companyA,payment.orderId().toString());

        var firstEvent=simulator.settleAndSignEvent(payment.providerOrderReference(),"SUCCEEDED");
        var secondEvent=simulator.settleAndSignEvent(payment.providerOrderReference(),"SUCCEEDED");
        var firstPayload=json.readTree(firstEvent.payload());
        var secondPayload=json.readTree(secondEvent.payload());
        String firstEventId=firstPayload.path("eventId").asText();
        String secondEventId=secondPayload.path("eventId").asText();
        assertThat(firstEventId).isNotBlank().isNotEqualTo(secondEventId);
        ownedPaymentEventIds.add(firstEventId);
        ownedPaymentEventIds.add(secondEventId);
        var retrieval=simulator.retrieve(payment.providerOrderReference());
        assertThat(firstPayload.path("providerTransactionReference").asText())
            .isEqualTo(retrieval.providerTransactionReference());
        assertThat(secondPayload.path("providerTransactionReference").asText())
            .isEqualTo(retrieval.providerTransactionReference());
        var firstReceipt=paymentEvents.accept(firstEvent.payload(),firstEvent.keyId(),
            firstEvent.issuedAt(),firstEvent.signature());
        assertThat(firstReceipt.duplicate()).isFalse();
        assertThat(firstReceipt.conflict()).isFalse();
        List<PaymentEventRepository.Completion> completions;
        if(concurrent) {
            var secondReceipt=paymentEvents.accept(secondEvent.payload(),secondEvent.keyId(),
                secondEvent.issuedAt(),secondEvent.signature());
            assertThat(secondReceipt.id()).isNotEqualTo(firstReceipt.id());
            assertThat(secondReceipt.duplicate()).isFalse();
            assertThat(secondReceipt.conflict()).isFalse();
            var claimed=new java.util.concurrent.CountDownLatch(2);
            try(var workers=java.util.concurrent.Executors.newFixedThreadPool(2)) {
                var first=workers.submit(()->completeSameTransactionEvent(claimed,retrieval));
                var second=workers.submit(()->completeSameTransactionEvent(claimed,retrieval));
                completions=List.of(first.get(20,java.util.concurrent.TimeUnit.SECONDS),
                    second.get(20,java.util.concurrent.TimeUnit.SECONDS));
            }
        } else {
            var first=paymentEventWorker.processPending().getFirst();
            assertThat(first.outcomeCode()).isEqualTo("SIMULATED_PAYMENT_VERIFIED");
            assertThat(first.transactionId()).isNotNull();
            assertThat(fixtures.queryForObject(
                "SELECT id FROM billing.payment_transactions WHERE order_id=?",
                UUID.class,payment.orderId())).isEqualTo(first.transactionId());
            var secondReceipt=paymentEvents.accept(secondEvent.payload(),secondEvent.keyId(),
                secondEvent.issuedAt(),secondEvent.signature());
            assertThat(secondReceipt.id()).isNotEqualTo(firstReceipt.id());
            assertThat(secondReceipt.duplicate()).isFalse();
            assertThat(secondReceipt.conflict()).isFalse();
            var second=paymentEventWorker.processPending().getFirst();
            assertThat(second.outcomeCode()).isEqualTo("DUPLICATE_TRANSACTION");
            assertThat(second.transactionId()).isEqualTo(first.transactionId());
            completions=List.of(first,second);
        }
        assertThat(completions).extracting(PaymentEventRepository.Completion::outcomeCode)
            .containsExactlyInAnyOrder("SIMULATED_PAYMENT_VERIFIED","DUPLICATE_TRANSACTION");
        assertThat(completions).allSatisfy(completion -> {
            assertThat(completion.processingState()).isEqualTo("APPLIED");
            assertThat(completion.attemptState()).isEqualTo("SUCCEEDED");
            assertThat(completion.transactionId()).isNotNull()
                .isEqualTo(completions.getFirst().transactionId());
        });
        assertThat(fixtures.queryForObject("""
            SELECT tgenabled='O' FROM pg_trigger
            WHERE tgrelid='billing.payment_transactions'::regclass
              AND tgname='billing_payment_transactions_immutable'
            """,Boolean.class)).isTrue();
        assertThatThrownBy(()->runtime.update(
            "UPDATE billing.payment_transactions SET amount=amount WHERE id=?",
            completions.getFirst().transactionId()))
            .isInstanceOf(org.springframework.dao.DataAccessException.class)
            .rootCause().isInstanceOfSatisfying(java.sql.SQLException.class,
                denied -> assertThat(denied.getSQLState()).isEqualTo("42501"));
        assertThatThrownBy(()->runtime.update(
            "DELETE FROM billing.payment_transactions WHERE id=?",
            completions.getFirst().transactionId()))
            .isInstanceOf(org.springframework.dao.DataAccessException.class)
            .rootCause().isInstanceOfSatisfying(java.sql.SQLException.class,
                denied -> assertThat(denied.getSQLState()).isEqualTo("42501"));
        assertThat(fixtures.queryForMap("""
            SELECT count(*) AS records,sum(amount) AS amount
            FROM billing.payment_transactions WHERE order_id=?
            """,payment.orderId()))
            .containsEntry("records",1L).containsEntry("amount",new java.math.BigDecimal("123.45"));
        assertThat(fixtures.queryForMap("""
            SELECT t.id,t.attempt_id,t.provider_transaction_reference,t.currency,
                   r.outcome_code,r.event_id
            FROM billing.payment_transactions t
            JOIN billing.payment_event_receipts r ON r.id=t.event_receipt_id
            WHERE t.order_id=?
            """,payment.orderId()))
            .containsEntry("id",completions.getFirst().transactionId())
            .containsEntry("attempt_id",payment.attemptId())
            .containsEntry("provider_transaction_reference",retrieval.providerTransactionReference())
            .containsEntry("currency","LKR")
            .containsEntry("outcome_code","SIMULATED_PAYMENT_VERIFIED");
        assertThat(fixtures.queryForList("""
            SELECT outcome_code FROM billing.payment_event_receipts
            WHERE event_id IN (?,?) AND processing_state='APPLIED' AND attempt_id=?
              AND provider_transaction_reference=? AND lease_owner IS NULL AND lease_until IS NULL
            """,String.class,firstEventId,secondEventId,payment.attemptId(),
            retrieval.providerTransactionReference()))
            .containsExactlyInAnyOrder("SIMULATED_PAYMENT_VERIFIED","DUPLICATE_TRANSACTION");
        assertThat(fixtures.queryForList("""
            SELECT reason_code FROM billing.financial_audit_details
            WHERE order_id=? AND operation='APPLY_PAYMENT_EVENT'
            """,String.class,payment.orderId()))
            .containsExactlyInAnyOrder("SIMULATED_PAYMENT_VERIFIED","DUPLICATE_TRANSACTION");
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.security_audit_events
            WHERE action='BILLING_PAYMENT_EVENT_APPLIED' AND actor_id=? AND company_id=?
              AND target_type='BILLING_ORDER' AND target_id=? AND outcome='SUCCEEDED'
            """,Long.class,account,companyA,payment.orderId().toString())).isEqualTo(2L);
        var attemptAfter=billingPayments.getAttempt(ownerGrant(authenticated),companyA,
            payment.orderId(),payment.attemptId());
        assertThat(attemptAfter.state().name()).isEqualTo("SUCCEEDED");
        assertThat(attemptAfter.version()).isEqualTo(attemptBefore.version()+1);
        assertOrderState(authenticated,payment.orderId(),"SIMULATED_PAYMENT_VERIFIED");
        assertThat(fixtures.queryForObject(
            "SELECT version FROM billing.orders WHERE id=?",Long.class,payment.orderId()))
            .isEqualTo(orderVersionBefore+1);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.notification_deliveries
            WHERE company_id=? AND template_parameters->>'orderId'=?
            """,Long.class,companyA,payment.orderId().toString())).isEqualTo(notificationsBefore);
        assertThat(fixtures.queryForObject(
            "SELECT entitled FROM platform.auth_companies WHERE id=?",Boolean.class,companyA)).isFalse();
        assertThat(fixtures.queryForMap(
            "SELECT state,version FROM billing.orders WHERE id=?",billingFixtureOrder))
            .isEqualTo(otherOrderBefore);
        assertThat(fixtures.queryForObject(
            "SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",
            Long.class,billingFixtureOrder)).isZero();
        mvc.perform(request(get("/api/v1/billing/orders/"+billingFixtureOrder
                    +"/payment-attempts/"+payment.attemptId()),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A))
            .andExpect(status().isNotFound());
        assertThat(paymentEventWorker.processPending()).isEmpty();
    }

    private PaymentEventRepository.Completion completeSameTransactionEvent(
            java.util.concurrent.CountDownLatch claimed,PaymentGateway.RetrievalResult retrieval)
            throws InterruptedException {
        UUID workerId=UUID.randomUUID();
        var events=paymentEventRepository.claim(workerId,1);
        assertThat(events).hasSize(1);
        claimed.countDown();
        if(!claimed.await(10,java.util.concurrent.TimeUnit.SECONDS))
            throw new IllegalStateException("Concurrent duplicate-transaction claims timed out");
        return paymentEventRepository.complete(events.getFirst().receiptId(),workerId,retrieval);
    }

    @Test
    @Transactional
    void stage03DistinctSuccessfulTransactionsArePreservedForReconciliation() throws Exception {
        TestTransaction.flagForRollback();
        TestTransaction.end();
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        fixtures.update("UPDATE platform.auth_companies SET entitled=false WHERE id=?",companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        PaymentFixture payment=createPaymentFixture(authenticated,planVersion,"distinct-success");

        TestTransaction.start();
        try {
            var firstEvent=simulator.settleAndSignEvent(
                payment.providerOrderReference(),"SUCCEEDED");
            paymentEvents.accept(firstEvent.payload(),firstEvent.keyId(),
                firstEvent.issuedAt(),firstEvent.signature());
            var first=paymentEventWorker.processPending().getFirst();
            assertThat(first.outcomeCode()).isEqualTo("SIMULATED_PAYMENT_VERIFIED");
            assertThat(first.transactionId()).isNotNull();

            var secondEvent=simulator.settleAsDistinctSuccessfulTransactionAndSignEvent(
                payment.providerOrderReference());
            paymentEvents.accept(secondEvent.payload(),secondEvent.keyId(),
                secondEvent.issuedAt(),secondEvent.signature());
            var second=paymentEventWorker.processPending().getFirst();
            assertThat(second.processingState()).isEqualTo("RECONCILIATION_REQUIRED");
            assertThat(second.outcomeCode()).isEqualTo("DISTINCT_SECOND_SUCCESS");
            assertThat(second.transactionId()).isNotNull().isNotEqualTo(first.transactionId());
            assertOrderState(authenticated,payment.orderId(),"SIMULATED_PAYMENT_REVIEW");
            assertThat(billingPayments.getAttempt(ownerGrant(authenticated),companyA,
                payment.orderId(),payment.attemptId()).state().name()).isEqualTo("SUCCEEDED");
            assertThat(fixtures.queryForObject(
                "SELECT entitled FROM platform.auth_companies WHERE id=?",
                Boolean.class,companyA)).isFalse();
        } finally {
            TestTransaction.flagForRollback();
            TestTransaction.end();
        }
    }

    @Test
    @Transactional
    void stage03LateSuccessAfterCancellationOrExpiryIsPreservedForReconciliation() throws Exception {
        TestTransaction.flagForRollback();
        TestTransaction.end();
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        PaymentFixture cancelled=createPaymentFixture(authenticated,planVersion,"late-cancel");
        PaymentFixture expired=createPaymentFixture(authenticated,planVersion,"late-expire");
        fixtures.update("""
            UPDATE billing.orders
            SET created_at=clock_timestamp()-interval '2 hours',
                expires_at=clock_timestamp()-interval '1 second'
            WHERE id=?
            """,expired.orderId());

        TestTransaction.start();
        try {
            var failure=simulator.settleAndSignEvent(
                cancelled.providerOrderReference(),"FAILED");
            paymentEvents.accept(failure.payload(),failure.keyId(),
                failure.issuedAt(),failure.signature());
            assertThat(paymentEventWorker.processPending()).singleElement()
                .satisfies(completion -> assertThat(completion.outcomeCode()).isEqualTo("FAILED"));
            cancelBillingOrder(authenticated,cancelled.orderId(),1,
                "late-cancel-key-"+UUID.randomUUID().toString().replace("-",""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CANCELLED"));

            var lateCancelled=simulator.settleAsDistinctSuccessfulTransactionAndSignEvent(
                cancelled.providerOrderReference());
            paymentEvents.accept(lateCancelled.payload(),lateCancelled.keyId(),
                lateCancelled.issuedAt(),lateCancelled.signature());
            var afterCancellation=paymentEventWorker.processPending().getFirst();
            assertThat(afterCancellation.processingState()).isEqualTo("RECONCILIATION_REQUIRED");
            assertThat(afterCancellation.outcomeCode()).isEqualTo("LATE_OR_CONTRADICTORY_SUCCESS");
            assertThat(afterCancellation.transactionId()).isNotNull();
            assertOrderState(authenticated,cancelled.orderId(),"CANCELLED");
            assertThat(billingPayments.getAttempt(ownerGrant(authenticated),companyA,
                cancelled.orderId(),cancelled.attemptId()).state().name()).isEqualTo("REVIEW");

            cancelBillingOrder(authenticated,expired.orderId(),1,
                "late-expire-key-"+UUID.randomUUID().toString().replace("-",""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("EXPIRED"));
            var lateExpired=simulator.settleAndSignEvent(
                expired.providerOrderReference(),"SUCCEEDED");
            paymentEvents.accept(lateExpired.payload(),lateExpired.keyId(),
                lateExpired.issuedAt(),lateExpired.signature());
            var afterExpiry=paymentEventWorker.processPending().getFirst();
            assertThat(afterExpiry.processingState()).isEqualTo("RECONCILIATION_REQUIRED");
            assertThat(afterExpiry.outcomeCode()).isEqualTo("LATE_OR_CONTRADICTORY_SUCCESS");
            assertThat(afterExpiry.transactionId()).isNotNull();
            assertOrderState(authenticated,expired.orderId(),"EXPIRED");
            assertThat(billingPayments.getAttempt(ownerGrant(authenticated),companyA,
                expired.orderId(),expired.attemptId()).state().name()).isEqualTo("REVIEW");
            assertThat(fixtures.queryForObject(
                "SELECT entitled FROM platform.auth_companies WHERE id=?",
                Boolean.class,companyA)).isTrue();
        } finally {
            TestTransaction.flagForRollback();
            TestTransaction.end();
        }
    }

    @Test
    @Transactional
    void stage03LaterFailureAndCancellationCannotEraseVerifiedPaymentEvidence() throws Exception {
        TestTransaction.flagForRollback();
        TestTransaction.end();
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        PaymentFixture payment=createPaymentFixture(authenticated,planVersion,"late-failure");

        TestTransaction.start();
        try {
            var success=simulator.settleAndSignEvent(
                payment.providerOrderReference(),"SUCCEEDED");
            paymentEvents.accept(success.payload(),success.keyId(),
                success.issuedAt(),success.signature());
            var applied=paymentEventWorker.processPending().getFirst();
            assertThat(applied.transactionId()).isNotNull();
            for(String state:List.of("FAILED","CANCELLED")) {
                var later=simulator.settleAndSignEvent(
                    payment.providerOrderReference(),state);
                paymentEvents.accept(later.payload(),later.keyId(),
                    later.issuedAt(),later.signature());
                var completion=paymentEventWorker.processPending().getFirst();
                assertThat(completion.processingState()).isEqualTo("RECONCILIATION_REQUIRED");
                assertThat(completion.outcomeCode()).isEqualTo("OUT_OF_ORDER_PROVIDER_EVENT");
                assertThat(completion.attemptState()).isEqualTo("SUCCEEDED");
                assertThat(completion.transactionId()).isNull();
                assertOrderState(authenticated,payment.orderId(),"SIMULATED_PAYMENT_VERIFIED");
            }
            assertThat(billingPayments.getAttempt(ownerGrant(authenticated),companyA,
                payment.orderId(),payment.attemptId()).state().name()).isEqualTo("SUCCEEDED");
        } finally {
            TestTransaction.flagForRollback();
            TestTransaction.end();
        }
    }

    @Test
    void stage03ConflictingEventIdentityCannotApplyPayment() throws Exception {
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        PaymentFixture payment=createPaymentFixture(authenticated,planVersion,"event-conflict");
        String eventId="conflicting-event-"+RUN;
        var first=signPaymentEvent(eventId,payment.providerOrderReference(),"sim-txn-conflict",
            new java.math.BigDecimal("123.45"),"LKR","SUCCEEDED");
        var conflicting=signPaymentEvent(eventId,payment.providerOrderReference(),
            "sim-txn-conflict-other",new java.math.BigDecimal("123.45"),"LKR","SUCCEEDED");

        var received=paymentEvents.accept(first.payload(),first.keyId(),
            first.issuedAt(),first.signature());
        var conflict=paymentEvents.accept(conflicting.payload(),conflicting.keyId(),
            conflicting.issuedAt(),conflicting.signature());
        assertThat(received.duplicate()).isFalse();
        assertThat(conflict.conflict()).isTrue();
        assertThat(fixtures.queryForMap("""
            SELECT processing_state,outcome_code,conflict_count,conflicting_digest
            FROM billing.payment_event_receipts WHERE event_id=?
            """,eventId))
            .containsEntry("processing_state","RECONCILIATION_REQUIRED")
            .containsEntry("outcome_code","CONFLICTING_EVENT_ID")
            .containsEntry("conflict_count",1);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.financial_audit_details
            WHERE order_id=? AND operation='PAYMENT_EVENT_CONFLICT'
              AND reason_code='CONFLICTING_EVENT_ID'
            """,Long.class,payment.orderId())).isEqualTo(1L);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.security_audit_events
            WHERE action='BILLING_PAYMENT_RECONCILIATION_REQUIRED'
              AND target_type='PAYMENT_ATTEMPT' AND target_id=? AND outcome='FAILED'
            """,Long.class,payment.attemptId().toString())).isEqualTo(1L);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.payment_transactions WHERE order_id=?
            """,Long.class,payment.orderId())).isZero();
        assertThat(paymentEventRepository.claim(UUID.randomUUID(),25)).isEmpty();
        assertOrderState(authenticated,payment.orderId(),"PENDING_PAYMENT");
        assertThat(billingPayments.getAttempt(ownerGrant(authenticated),companyA,
            payment.orderId(),payment.attemptId()).state().name()).isEqualTo("PENDING");
    }

    @Test
    @Transactional
    void stage03ConcurrentReceiptDuringProcessingIsIdempotent() throws Exception {
        TestTransaction.flagForRollback();
        TestTransaction.end();
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        fixtures.update("UPDATE platform.auth_companies SET entitled=false WHERE id=?",companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        PaymentFixture payment=createPaymentFixture(authenticated,planVersion,"concurrent-process");
        String eventId="concurrent-process-"+RUN;
        var initialRetrieval=simulator.retrieve(payment.providerOrderReference());
        var signed=signPaymentEvent(eventId,payment.providerOrderReference(),
            initialRetrieval.providerTransactionReference(),initialRetrieval.amount(),
            initialRetrieval.currency(),"PENDING");
        assertThat(paymentEvents.accept(signed.payload(),signed.keyId(),
            signed.issuedAt(),signed.signature()).duplicate()).isFalse();

        var retrievalStarted=new java.util.concurrent.CountDownLatch(1);
        var allowRetrieval=new java.util.concurrent.CountDownLatch(1);
        PaymentGateway blockingGateway=new PaymentGateway() {
            @Override public String providerCode() { return "INTERNAL_SIMULATOR"; }
            @Override public String environment() { return "TEST"; }
            @Override public CheckoutResult initiate(CheckoutRequest request) {
                throw new UnsupportedOperationException("The blocking worker does not initiate checkout");
            }
            @Override public RetrievalResult retrieve(String providerOrderReference) {
                retrievalStarted.countDown();
                try {
                    if(!allowRetrieval.await(10,java.util.concurrent.TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Concurrent retrieval release timed out");
                    }
                } catch(InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Concurrent retrieval was interrupted",interrupted);
                }
                return simulator.retrieve(providerOrderReference);
            }
        };
        var worker=new PaymentEventWorker(paymentEventRepository,blockingGateway);
        List<PaymentEventRepository.Completion> completions;
        try(var processingThread=java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var processing=processingThread.submit(worker::processPending);
            try {
                assertThat(retrievalStarted.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                assertThat(paymentEvents.accept(signed.payload(),signed.keyId(),
                    signed.issuedAt(),signed.signature()).duplicate()).isTrue();
                assertThat(worker.processPending()).isEmpty();
            } finally {
                allowRetrieval.countDown();
            }
            completions=processing.get(20,java.util.concurrent.TimeUnit.SECONDS);
        }

        assertThat(completions).singleElement().satisfies(completion -> {
            assertThat(completion.processingState()).isEqualTo("APPLIED");
            assertThat(completion.outcomeCode()).isEqualTo("PENDING");
            assertThat(completion.attemptState()).isEqualTo("PENDING");
            assertThat(completion.transactionId()).isNull();
        });
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.payment_event_receipts WHERE event_id=?
            """,Long.class,eventId)).isEqualTo(1L);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.payment_transactions WHERE order_id=?
            """,Long.class,payment.orderId())).isZero();
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.financial_audit_details
            WHERE order_id=? AND operation='APPLY_PAYMENT_EVENT'
              AND reason_code='PENDING'
            """,Long.class,payment.orderId())).isEqualTo(1L);
        assertOrderState(authenticated,payment.orderId(),"PENDING_PAYMENT");
        assertThat(fixtures.queryForObject(
            "SELECT entitled FROM platform.auth_companies WHERE id=?",
            Boolean.class,companyA)).isFalse();
    }

    @Test
    void stage03ConcurrentEventReceiptClaimsRecoverLeaseAndRejectStaleWorker() throws Exception {
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        PaymentFixture payment=createPaymentFixture(authenticated,planVersion,"event-lease");
        String eventId="concurrent-event-"+RUN;
        var event=signPaymentEvent(eventId,payment.providerOrderReference(),null,
            new java.math.BigDecimal("123.45"),"LKR","PENDING");
        var ready=new java.util.concurrent.CountDownLatch(2);
        var start=new java.util.concurrent.CountDownLatch(1);
        List<PaymentEventRepository.Receipt> receipts;
        try(var workers=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first=workers.submit(()->{
                ready.countDown();
                if(!start.await(10,java.util.concurrent.TimeUnit.SECONDS))
                    throw new IllegalStateException("Concurrent event receive start timed out");
                return paymentEvents.accept(event.payload(),event.keyId(),
                    event.issuedAt(),event.signature());
            });
            var second=workers.submit(()->{
                ready.countDown();
                if(!start.await(10,java.util.concurrent.TimeUnit.SECONDS))
                    throw new IllegalStateException("Concurrent event receive start timed out");
                return paymentEvents.accept(event.payload(),event.keyId(),
                    event.issuedAt(),event.signature());
            });
            assertThat(ready.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            start.countDown();
            receipts=List.of(first.get(20,java.util.concurrent.TimeUnit.SECONDS),
                second.get(20,java.util.concurrent.TimeUnit.SECONDS));
        }
        assertThat(receipts).extracting(PaymentEventRepository.Receipt::id)
            .containsOnly(receipts.getFirst().id());
        assertThat(receipts).extracting(PaymentEventRepository.Receipt::duplicate)
            .containsExactlyInAnyOrder(false,true);
        assertThat(fixtures.queryForObject(
            "SELECT count(*) FROM billing.payment_event_receipts WHERE event_id=?",
            Long.class,eventId)).isEqualTo(1L);

        UUID firstWorker=UUID.randomUUID(),secondWorker=UUID.randomUUID();
        var claimReady=new java.util.concurrent.CountDownLatch(2);
        var claimStart=new java.util.concurrent.CountDownLatch(1);
        List<UUID> initialClaimOwners;
        try(var workers=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first=workers.submit(()->claimOnce(firstWorker,claimReady,claimStart));
            var second=workers.submit(()->claimOnce(secondWorker,claimReady,claimStart));
            assertThat(claimReady.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            claimStart.countDown();
            initialClaimOwners=java.util.Arrays.asList(
                first.get(20,java.util.concurrent.TimeUnit.SECONDS),
                second.get(20,java.util.concurrent.TimeUnit.SECONDS));
        }
        assertThat(initialClaimOwners).filteredOn(Objects::nonNull).hasSize(1);
        UUID leaseOwner=initialClaimOwners.getFirst()==null?secondWorker:firstWorker;
        UUID recoveredWorker=UUID.randomUUID();
        assertThat(fixtures.update("""
            UPDATE billing.payment_event_receipts
            SET lease_until=clock_timestamp()-interval '1 second'
            WHERE id=?
            """,receipts.getFirst().id())).isEqualTo(1);
        assertThat(paymentEventRepository.claim(recoveredWorker,1))
            .singleElement().extracting(PaymentEventRepository.ClaimedEvent::receiptId)
            .isEqualTo(receipts.getFirst().id());

        var unavailable=retrieval("INTERNAL_SIMULATOR","TEST",
            payment.providerOrderReference(),null,null,null,"UNAVAILABLE");
        assertThatThrownBy(()->paymentEventRepository.complete(
            receipts.getFirst().id(),leaseOwner,unavailable))
            .isInstanceOf(org.springframework.dao.DataAccessException.class)
            .hasMessageContaining("Payment event claim is stale");
        var recovered=paymentEventRepository.complete(
            receipts.getFirst().id(),recoveredWorker,unavailable);
        assertThat(recovered.outcomeCode()).isEqualTo("RETRIEVAL_UNAVAILABLE");
        assertThat(recovered.transactionId()).isNull();
        assertThatThrownBy(()->paymentEventRepository.complete(
            receipts.getFirst().id(),leaseOwner,unavailable))
            .isInstanceOf(org.springframework.dao.DataAccessException.class)
            .hasMessageContaining("Payment event claim is stale");
        assertThat(fixtures.queryForObject("""
            SELECT processing_state FROM billing.payment_event_receipts WHERE id=?
            """,String.class,receipts.getFirst().id())).isEqualTo("RECONCILIATION_REQUIRED");
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.payment_transactions WHERE order_id=?
            """,Long.class,payment.orderId())).isZero();
        assertThat(billingPayments.getAttempt(ownerGrant(authenticated),companyA,
            payment.orderId(),payment.attemptId()).state().name()).isEqualTo("UNKNOWN");
        assertOrderState(authenticated,payment.orderId(),"PENDING_PAYMENT");
    }

    @Test
    void stage03ConcurrentCheckoutUsesOneAttemptAndRejectsKeyOrAttemptBypass() throws Exception {
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        var created=createBillingOrder(authenticated,planVersion,
            "concurrent-payment-order-"+UUID.randomUUID().toString().replace("-",""))
            .andExpect(status().isCreated()).andReturn();
        UUID orderId=UUID.fromString(json.readTree(created.getResponse().getContentAsString())
            .path("id").asText());
        ownedBillingOrders.add(orderId);
        String key="concurrent-payment-key-"+UUID.randomUUID().toString().replace("-","");
        var ready=new java.util.concurrent.CountDownLatch(2);
        var start=new java.util.concurrent.CountDownLatch(1);
        List<MvcResult> results;
        try(var workers=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first=workers.submit(()->{
                ready.countDown();
                if(!start.await(10,java.util.concurrent.TimeUnit.SECONDS))
                    throw new IllegalStateException("Concurrent checkout start timed out");
                return startPaymentRequest(authenticated,orderId,key).andReturn();
            });
            var second=workers.submit(()->{
                ready.countDown();
                if(!start.await(10,java.util.concurrent.TimeUnit.SECONDS))
                    throw new IllegalStateException("Concurrent checkout start timed out");
                return startPaymentRequest(authenticated,orderId,key).andReturn();
            });
            assertThat(ready.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            start.countDown();
            results=List.of(first.get(30,java.util.concurrent.TimeUnit.SECONDS),
                second.get(30,java.util.concurrent.TimeUnit.SECONDS));
        }
        assertThat(results).allSatisfy(result ->
            assertThat(result.getResponse().getStatus()).isEqualTo(201));
        UUID firstAttempt=UUID.fromString(json.readTree(
            results.getFirst().getResponse().getContentAsString()).path("id").asText());
        UUID secondAttempt=UUID.fromString(json.readTree(
            results.getLast().getResponse().getContentAsString()).path("id").asText());
        assertThat(firstAttempt).isEqualTo(secondAttempt);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.payment_attempts WHERE order_id=?
            """,Long.class,orderId)).isEqualTo(1L);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.payment_attempt_idempotency
            WHERE account_id=? AND company_id=?
            """,Long.class,account,companyA)).isEqualTo(1L);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.financial_audit_details
            WHERE order_id=? AND operation='CREATE_PAYMENT_ATTEMPT'
            """,Long.class,orderId)).isEqualTo(1L);

        startPaymentRequest(authenticated,orderId,
            "different-unresolved-attempt-"+UUID.randomUUID().toString().replace("-",""))
            .andExpect(status().isConflict());
        var secondOrder=createBillingOrder(authenticated,planVersion,
            "different-payment-order-"+UUID.randomUUID().toString().replace("-",""))
            .andExpect(status().isCreated()).andReturn();
        UUID secondOrderId=UUID.fromString(json.readTree(
            secondOrder.getResponse().getContentAsString()).path("id").asText());
        ownedBillingOrders.add(secondOrderId);
        startPaymentRequest(authenticated,secondOrderId,key)
            .andExpect(status().isConflict());
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.payment_attempts WHERE order_id=?
            """,Long.class,secondOrderId)).isZero();
    }

    @Test
    void stage03CancellationAndCheckoutRacePreservesOrderLockingInvariants() throws Exception {
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        var created=createBillingOrder(authenticated,planVersion,
            "checkout-cancel-race-"+UUID.randomUUID().toString().replace("-",""))
            .andExpect(status().isCreated()).andReturn();
        UUID orderId=UUID.fromString(json.readTree(created.getResponse().getContentAsString())
            .path("id").asText());
        ownedBillingOrders.add(orderId);
        String paymentKey="race-payment-"+UUID.randomUUID().toString().replace("-","");
        String cancelKey="race-cancel-"+UUID.randomUUID().toString().replace("-","");
        var ready=new java.util.concurrent.CountDownLatch(2);
        var start=new java.util.concurrent.CountDownLatch(1);
        MvcResult paymentResult;
        MvcResult cancellationResult;
        try(var workers=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var payment=workers.submit(()->{
                ready.countDown();
                if(!start.await(10,java.util.concurrent.TimeUnit.SECONDS))
                    throw new IllegalStateException("Checkout/cancellation race start timed out");
                return startPaymentRequest(authenticated,orderId,paymentKey).andReturn();
            });
            var cancellation=workers.submit(()->{
                ready.countDown();
                if(!start.await(10,java.util.concurrent.TimeUnit.SECONDS))
                    throw new IllegalStateException("Checkout/cancellation race start timed out");
                return cancelBillingOrder(authenticated,orderId,1,cancelKey).andReturn();
            });
            assertThat(ready.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            start.countDown();
            paymentResult=payment.get(30,java.util.concurrent.TimeUnit.SECONDS);
            cancellationResult=cancellation.get(30,java.util.concurrent.TimeUnit.SECONDS);
        }
        int paymentStatus=paymentResult.getResponse().getStatus();
        int cancellationStatus=cancellationResult.getResponse().getStatus();
        assertThat(paymentStatus+"/"+cancellationStatus)
            .as("Only checkout-first (201/409) or cancellation-first (409/200) is valid; checkout=%s; cancellation=%s",
                exceptionSummary(paymentResult.getResolvedException()),
                exceptionSummary(cancellationResult.getResolvedException()))
            .isIn("201/409","409/200");
        String expectedOrderState=cancellationStatus==200?"CANCELLED":"PENDING_PAYMENT";
        assertThat(fixtures.queryForObject(
            "SELECT state FROM billing.orders WHERE id=?",String.class,orderId))
            .isEqualTo(expectedOrderState);
        long attempts=fixtures.queryForObject(
            "SELECT count(*) FROM billing.payment_attempts WHERE order_id=?",
            Long.class,orderId);
        assertThat(attempts).isEqualTo(cancellationStatus==200?0:1);
    }

    @Test
    @Transactional
    void stage03PaymentPersistenceFailureRollsBackAndCanBeSafelyRetried() throws Exception {
        TestTransaction.flagForRollback();
        TestTransaction.end();
        UUID planVersion=prepareBillingCatalogueFixture(12345,7);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        fixtures.update("UPDATE platform.auth_companies SET entitled=false WHERE id=?",companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        PaymentFixture payment=createPaymentFixture(authenticated,planVersion,"payment-rollback");
        simulator.settleAndSignEvent(payment.providerOrderReference(),"SUCCEEDED");
        var providerEvidence=simulator.retrieve(payment.providerOrderReference());
        var event=signPaymentEvent("payment-rollback-"+RUN,
            payment.providerOrderReference(),providerEvidence.providerTransactionReference(),
            new java.math.BigDecimal("123.45"),"LKR","SUCCEEDED");
        var receipt=paymentEvents.accept(event.payload(),event.keyId(),
            event.issuedAt(),event.signature());
        UUID firstWorker=UUID.randomUUID();
        assertThat(paymentEventRepository.claim(firstWorker,1))
            .singleElement().extracting(PaymentEventRepository.ClaimedEvent::receiptId)
            .isEqualTo(receipt.id());

        long appliedAuditBefore=fixtures.queryForObject("""
            SELECT count(*) FROM platform.security_audit_events
            WHERE action='BILLING_PAYMENT_EVENT_APPLIED' AND target_type='BILLING_ORDER'
              AND target_id=?
            """,Long.class,payment.orderId().toString());
        long notificationCountBefore=fixtures.queryForObject("""
            SELECT count(*) FROM platform.notification_deliveries
            WHERE company_id=? AND template_parameters->>'orderId'=?
            """,Long.class,companyA,payment.orderId().toString());
        installPaymentEventAuditFailureHook(payment.orderId());
        assertThatThrownBy(()->paymentEventRepository.complete(
            receipt.id(),firstWorker,providerEvidence))
            .isInstanceOf(org.springframework.dao.DataAccessException.class)
            .hasMessageContaining("Synthetic payment persistence failure");

        assertThat(fixtures.queryForObject(
            "SELECT count(*) FROM billing.payment_transactions WHERE order_id=?",
            Long.class,payment.orderId())).isZero();
        assertThat(fixtures.queryForObject(
            "SELECT state FROM billing.orders WHERE id=?",String.class,payment.orderId()))
            .isEqualTo("PENDING_PAYMENT");
        assertThat(fixtures.queryForObject(
            "SELECT state FROM billing.payment_attempts WHERE id=?",
            String.class,payment.attemptId())).isEqualTo("PENDING");
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.financial_audit_details
            WHERE order_id=? AND operation='APPLY_PAYMENT_EVENT'
            """,Long.class,payment.orderId())).isZero();
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.security_audit_events
            WHERE action='BILLING_PAYMENT_EVENT_APPLIED' AND target_type='BILLING_ORDER'
              AND target_id=?
            """,Long.class,payment.orderId().toString())).isEqualTo(appliedAuditBefore);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.notification_deliveries
            WHERE company_id=? AND template_parameters->>'orderId'=?
            """,Long.class,companyA,payment.orderId().toString())).isEqualTo(notificationCountBefore);
        assertThat(fixtures.queryForMap("""
            SELECT processing_state,attempt_id,retrieval_state,lease_owner
            FROM billing.payment_event_receipts WHERE id=?
            """,receipt.id()))
            .containsEntry("processing_state","PROCESSING")
            .containsEntry("attempt_id",payment.attemptId())
            .containsEntry("retrieval_state",null)
            .containsEntry("lease_owner",firstWorker);

        removeBillingRollbackHook();
        assertThat(fixtures.update("""
            UPDATE billing.payment_event_receipts
            SET lease_until=clock_timestamp()-interval '1 second'
            WHERE id=?
            """,receipt.id())).isEqualTo(1);
        TestTransaction.start();
        try {
            var retry=paymentEventWorker.processPending();
            assertThat(retry).singleElement().satisfies(completion -> {
                assertThat(completion.processingState()).isEqualTo("APPLIED");
                assertThat(completion.outcomeCode()).isEqualTo("SIMULATED_PAYMENT_VERIFIED");
                assertThat(completion.transactionId()).isNotNull();
            });
            assertOrderState(authenticated,payment.orderId(),"SIMULATED_PAYMENT_VERIFIED");
            assertThat(billingPayments.getAttempt(ownerGrant(authenticated),companyA,
                payment.orderId(),payment.attemptId()).state().name()).isEqualTo("SUCCEEDED");
            assertThat(fixtures.queryForObject(
                "SELECT entitled FROM platform.auth_companies WHERE id=?",
                Boolean.class,companyA)).isFalse();
        } finally {
            TestTransaction.flagForRollback();
            TestTransaction.end();
        }
    }

    @Test void stage02ConcurrentHttpCreateHasOneOutcomeAndFailedAuditRollsBack() throws Exception {
        UUID planVersion=prepareBillingCatalogueFixture(30000,11);
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        BrowserAuthentication authenticated=authenticateOwner();
        String concurrentKey="parallel-create-"+UUID.randomUUID().toString().replace("-","");
        var ready=new java.util.concurrent.CountDownLatch(2);
        var start=new java.util.concurrent.CountDownLatch(1);
        try(var workers=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first=workers.submit(()->{
                ready.countDown();
                if(!start.await(10,java.util.concurrent.TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent billing request start timed out");
                }
                return createBillingOrder(authenticated,planVersion,concurrentKey).andReturn();
            });
            var second=workers.submit(()->{
                ready.countDown();
                if(!start.await(10,java.util.concurrent.TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent billing request start timed out");
                }
                return createBillingOrder(authenticated,planVersion,concurrentKey).andReturn();
            });
            assertThat(ready.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            start.countDown();
            var firstResult=first.get(30,java.util.concurrent.TimeUnit.SECONDS);
            var secondResult=second.get(30,java.util.concurrent.TimeUnit.SECONDS);
            assertThat(firstResult.getResponse().getStatus()).as(creationFailure(firstResult)).isEqualTo(201);
            assertThat(secondResult.getResponse().getStatus()).as(creationFailure(secondResult)).isEqualTo(201);
            UUID firstOrder=UUID.fromString(json.readTree(firstResult.getResponse().getContentAsString())
                .path("id").asText());
            UUID secondOrder=UUID.fromString(json.readTree(secondResult.getResponse().getContentAsString())
                .path("id").asText());
            assertThat(firstOrder).isEqualTo(secondOrder);
            ownedBillingOrders.add(firstOrder);
            assertBillingCreateEffects(firstOrder,concurrentKey,1);
            assertThat(fixtures.queryForObject("""
                SELECT count(*) FROM billing.orders
                WHERE account_id=? AND company_id=? AND plan_version_id=?
                """,Long.class,account,companyA,planVersion)).isEqualTo(1L);
        }

        installBillingAuditFailureHook();
        String rollbackKey="rollback-create-"+UUID.randomUUID().toString().replace("-","");
        createBillingOrder(authenticated,planVersion,rollbackKey)
            .andExpect(status().isServiceUnavailable());
        String rollbackDigest=com.saaserp.erp.platform.billing.application.BillingService
            .digestIdempotencyKey(rollbackKey);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.order_idempotency
            WHERE account_id=? AND company_id=? AND operation='CREATE_ORDER'
              AND idempotency_digest=?
            """,Long.class,account,companyA,rollbackDigest)).isZero();
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.orders
            WHERE account_id=? AND company_id=? AND plan_version_id=?
            """,Long.class,account,companyA,planVersion)).isEqualTo(1L);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.financial_audit_details
            WHERE account_id=? AND company_id=? AND operation='CREATE_ORDER'
            """,Long.class,account,companyA)).isEqualTo(1L);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.security_audit_events
            WHERE actor_id=? AND company_id=? AND action='BILLING_ORDER_CREATED'
            """,Long.class,account,companyA)).isEqualTo(1L);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.notification_deliveries
            WHERE account_id=? AND company_id=? AND kind='BILLING_ORDER_CREATED'
            """,Long.class,account,companyA)).isEqualTo(1L);
    }
    @Test void catalogueAdministrationRequiresAPlatformSession() throws Exception {
        mvc.perform(request(get("/api/v1/platform/catalog/products"),A))
            .andExpect(status().isUnauthorized());
    }
    @Test void cookieCannotBeManuallyReusedAtAnotherCompany() throws Exception {
        Cookie cookie = authenticated();
        mvc.perform(request(get("/api/v1/auth/session"),B).cookie(cookie)).andExpect(status().isUnauthorized());
    }
    @Test void siblingOriginUnknownHostAndHttpAreRejected() throws Exception {
        mvc.perform(request(get("/api/v1/auth/csrf"),A).header("Origin","https://"+B)).andExpect(status().isForbidden());
        mvc.perform(request(get("/api/v1/auth/csrf"),"unknown.test")).andExpect(status().isForbidden());
        mvc.perform(request(get("/api/v1/auth/csrf"),A).secure(false)).andExpect(status().isForbidden());
    }
    @Test void committedRevocationRejectsEvenAValidRedisSession() throws Exception {
        Cookie cookie = authenticated();
        fixtures.update("UPDATE platform.authentication_sessions SET revoked_at = CURRENT_TIMESTAMP WHERE account_id = ?",account);
        mvc.perform(request(get("/api/v1/auth/session"),A).cookie(cookie)).andExpect(status().isUnauthorized());
    }
    @Test void membershipRemovalAndReactivationCannotResurrectAnOldSession() throws Exception {
        Cookie cookie = authenticated();
        fixtures.update("UPDATE platform.company_memberships SET membership_status = 'SUSPENDED' WHERE account_id = ?",account);
        fixtures.update("UPDATE platform.company_memberships SET membership_status = 'ACTIVE' WHERE account_id = ?",account);
        mvc.perform(request(get("/api/v1/auth/session"),A).cookie(cookie)).andExpect(status().isUnauthorized());
    }
    @Test void accountDisabledAndReenabledCannotResurrectAnOldSession() throws Exception {
        Cookie cookie = authenticated();
        fixtures.update("UPDATE platform.accounts SET status = 'SUSPENDED' WHERE id = ?",account);
        fixtures.update("UPDATE platform.accounts SET status = 'ACTIVE' WHERE id = ?",account);
        mvc.perform(request(get("/api/v1/auth/session"),A).cookie(cookie)).andExpect(status().isUnauthorized());
    }
    @Test void suspendedCompanyAndWithdrawnEntitlementDenyCurrentSessions() throws Exception {
        Cookie cookie = authenticated();
        fixtures.update("UPDATE platform.auth_companies SET entitled = false WHERE id = ?",companyA);
        mvc.perform(request(get("/api/v1/auth/session"),A).cookie(cookie)).andExpect(status().isUnauthorized());
        fixtures.update("UPDATE platform.auth_companies SET status = 'SUSPENDED' WHERE id = ?",companyA);
        login(A,csrf(A),PASSWORD).andExpect(status().isUnauthorized());
    }
    @Test void requiredMfaAtAnyPolicyLevelDeniesPasswordOnlyAccess() throws Exception {
        for (String table : List.of("accounts","company_memberships","auth_companies")) {
            String where = table.equals("company_memberships") ? "account_id" : "id";
            UUID id = table.equals("auth_companies") ? companyA : account;
            // Test-only table/column constants, never external identifiers.
            fixtures.update("UPDATE platform." + table + " SET mfa_required = true WHERE " + where + " = ?",id);
            login(A,csrf(A),PASSWORD).andExpect(status().isUnauthorized());
            fixtures.update("UPDATE platform." + table + " SET mfa_required = false WHERE " + where + " = ?",id);
        }
        Cookie cookie = authenticated();
        fixtures.update("UPDATE platform.company_memberships SET privileged = true WHERE account_id = ?",account);
        mvc.perform(request(get("/api/v1/auth/session"),A).cookie(cookie)).andExpect(status().isUnauthorized());
    }
    @Test void restoredAuthenticatedSnapshotCannotUndoCommittedPostgresRevocation() throws Exception {
        Cookie cookie=authenticated();String id=decode(cookie);
        String key=NS+":v2:"+sessionEpoch+":sessions:"+id;
        var fresh=mvc.perform(request(get("/api/v1/auth/csrf"),A).cookie(cookie)).andReturn();
        String token=json.readTree(fresh.getResponse().getContentAsString()).get("token").asText();
        var snapshot=rawSessions.opsForHash().entries(key);
        assertThat(snapshot).isNotEmpty();
        mvc.perform(form("/api/v1/auth/logout",A).cookie(cookie).header("X-CSRF-TOKEN",token)).andExpect(status().isNoContent());
        try {
            snapshot.forEach((field,value)->rawSessions.opsForHash().put(key,field,value));
            assertThat(sessions.findById(id)).isNotNull(); // Authentic bytes still are not current authority.
            mvc.perform(request(get("/api/v1/auth/session"),A).cookie(cookie)).andExpect(status().isUnauthorized());
        } finally {rawSessions.delete(key);}
    }

    @Test void logoutCommitsRevocationAndDeletesTheRedisSession() throws Exception {
        Cookie cookie = authenticated(); String id = decode(cookie);
        var fresh = mvc.perform(request(get("/api/v1/auth/csrf"),A).cookie(cookie)).andReturn();
        String token = json.readTree(fresh.getResponse().getContentAsString()).get("token").asText();
        mvc.perform(form("/api/v1/auth/logout",A).cookie(cookie).header("X-CSRF-TOKEN",token)).andExpect(status().isNoContent());
        assertThat(sessions.findById(id)).isNull();
        assertThat(runtime.queryForObject("SELECT count(*) FROM platform.authentication_sessions WHERE account_id = ? AND revoked_at IS NOT NULL",Long.class,account)).isEqualTo(1L);
        mvc.perform(request(get("/api/v1/auth/session"),A).cookie(cookie)).andExpect(status().isUnauthorized());
    }
    @Test void realRedisIdleExpirationAndExplicitInvalidationAreRejected() throws Exception {
        Cookie cookie = authenticated(); String id = decode(cookie);
        Session stored = sessions.findById(id);
        stored.setLastAccessedTime(Instant.now().minusSeconds(1800));
        mvc.perform(request(get("/api/v1/auth/session"),A).cookie(cookie)).andExpect(status().isUnauthorized());
        Cookie another = authenticated(); sessions.deleteById(decode(another));
        mvc.perform(request(get("/api/v1/auth/session"),A).cookie(another)).andExpect(status().isUnauthorized());
    }
    @Test void absoluteExpirationWinsEvenWhenRedisActivityIsFresh() throws Exception {
        Cookie cookie = authenticated(); Session stored = sessions.findById(decode(cookie));
        var context = (SecurityContextImpl) stored.getAttribute("SPRING_SECURITY_CONTEXT");
        var g = (SessionGrant)context.getAuthentication().getPrincipal();
        var expired = new SessionGrant(g.id(),g.accountId(),g.companyId(),g.hostname(),g.accountVersion(),g.membershipVersion(),g.companyVersion(),Instant.now().minusSeconds(43200),false);
        stored.setAttribute("SPRING_SECURITY_CONTEXT",new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(expired,null,List.of(new SimpleGrantedAuthority("COMPANY_SESSION")))));
        mvc.perform(request(get("/api/v1/auth/session"),A).cookie(cookie)).andExpect(status().isUnauthorized());
    }
    @Test void runtimeCannotSelfActivateAccountsOrGrantMembership() {
        assertThatThrownBy(() -> runtime.update("UPDATE platform.accounts SET status = 'ACTIVE' WHERE id = ?",account))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> runtime.update("UPDATE platform.company_memberships SET membership_status = 'ACTIVE' WHERE account_id = ?",account))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
    @Test void normalizedUniqueConstraintPreventsDuplicateAccounts() {
        assertThat(identities.registerCustomer(UUID.randomUUID(),email,encoder.encode(PASSWORD),
            A,"d".repeat(64),"test-encrypted-delivery")).isFalse();
        assertThat(runtime.queryForObject("SELECT count(*) FROM platform.accounts WHERE normalized_email = ?",Long.class,email)).isEqualTo(1L);
    }
    @Test void registrationIsPendingUnverifiedAndGenericOnDuplicate() throws Exception {
        String registered = "new-" + email; ownedLimiterIdentities.add(registered);
        var csrf = csrf(A);
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(form("/api/v1/auth/register",A).cookie(csrf.cookie()).header("X-CSRF-TOKEN",csrf.token())
                .param("email",registered.toUpperCase(java.util.Locale.ROOT)).param("password",PASSWORD))
                .andExpect(status().isAccepted()).andExpect(content().string(""));
        }
        var row = runtime.queryForMap("SELECT status,email_verified,password_hash,id FROM platform.accounts WHERE normalized_email = ?",registered);
        assertThat(row.get("status")).isEqualTo("PENDING_EMAIL");
        assertThat(row.get("email_verified")).isEqualTo(false);
        assertThat((String)row.get("password_hash")).startsWith("$argon2id$");
        assertThat(runtime.queryForObject("SELECT count(*) FROM platform.company_memberships WHERE account_id = ?",Long.class,row.get("id"))).isZero();
        assertThat(runtime.queryForObject("SELECT count(*) FROM platform.account_registrations WHERE account_id = ?",Long.class,row.get("id"))).isEqualTo(1L);
        assertThat(runtime.queryForObject("SELECT manual_approval_required FROM platform.account_registrations WHERE account_id = ?",Boolean.class,row.get("id"))).isTrue();
        assertThat(runtime.queryForObject("SELECT count(*) FROM platform.account_tokens WHERE account_id=? AND purpose='EMAIL_VERIFY'",Long.class,row.get("id"))).isEqualTo(1L);
    }
    @Test void invalidAndCompromisedRegistrationIsRejected() throws Exception {
        var csrf = csrf(A);
        for (String supplied : List.of("short", "known compromised passphrase")) {
            mvc.perform(form("/api/v1/auth/register",A).cookie(csrf.cookie()).header("X-CSRF-TOKEN",csrf.token())
                .param("email",email).param("password",supplied)).andExpect(status().isBadRequest())
                .andExpect(content().json("{\"code\":\"invalid_request\"}"));
        }
    }
    @Test void repeatedAuthenticationIsRateLimited() throws Exception {
        var csrf = csrf(A);
        for (int attempt=0; attempt<10; attempt++) login(A,csrf,"incorrect").andExpect(status().isUnauthorized());
        login(A,csrf,"incorrect").andExpect(status().isTooManyRequests());
    }
    private static String blocklist() {
        try {
            var path = java.nio.file.Files.createTempFile("hich-auth-test-blocklist-", ".txt");
            java.nio.file.Files.writeString(path,digest("known compromised passphrase"));
            path.toFile().deleteOnExit(); return path.toString();
        } catch (java.io.IOException failure) { throw new IllegalStateException(failure); }
    }
    private static String digest(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException failure) { throw new IllegalStateException(failure); }
    }
    private static String newPaymentTestKey() {
        byte[] key=new byte[32];
        TEST_RANDOM.nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }
    @Test void concurrentRegistrationHasExactlyOneWinningInsert() throws Exception {
        String registered = "new-" + email;
        String hash = encoder.encode(PASSWORD);
        var ready = new java.util.concurrent.CountDownLatch(1);
        try (var workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> { ready.await(); return registerCustomer(registered,hash); });
            var second = workers.submit(() -> { ready.await(); return registerCustomer(registered,hash); });
            ready.countDown();
            int winners = (first.get(10,java.util.concurrent.TimeUnit.SECONDS) ? 1 : 0)
                + (second.get(10,java.util.concurrent.TimeUnit.SECONDS) ? 1 : 0);
            assertThat(winners).isEqualTo(1);
        }
    }

    private boolean registerCustomer(String normalizedEmail,String encodedPassword) {
        return identities.registerCustomer(UUID.randomUUID(),normalizedEmail,encodedPassword,
            A,digest(UUID.randomUUID().toString()),"test-encrypted-delivery");
    }
    private BrowserAuthentication authenticateOwner() throws Exception {
        fixtures.update("UPDATE platform.company_memberships SET auth_role='OWNER' WHERE account_id=? AND company_id=?",
            account,companyA);
        return authenticateWithMfa();
    }
    private BrowserAuthentication authenticateWithMfa() throws Exception {
        fixtures.update("UPDATE platform.accounts SET mfa_required=true WHERE id=?",account);
        fixtures.update("UPDATE platform.auth_companies SET mfa_required=true,totp_allowed=true WHERE id=?",companyA);
        fixtures.update("""
            UPDATE platform.company_memberships
            SET mfa_required=true,totp_allowed=true,mfa_enrollment_until=clock_timestamp()+interval '15 minutes'
            WHERE account_id=? AND company_id=?
            """,account,companyA);
        if(ownerAuthenticator==null)ownerAuthenticator=new WebAuthnTestAuthenticator();
        Csrf csrf=csrf(A);
        mfaLimiterScopes.add("start:"+email);
        var started=mvc.perform(form("/api/v1/auth/mfa/start",A)
                .cookie(csrf.cookie()).header("X-CSRF-TOKEN",csrf.token())
                .param("email",email).param("password",PASSWORD))
            .andExpect(status().isAccepted()).andReturn();
        Cookie partial=cookie(started);
        Session pending=sessions.findById(decode(partial));
        assertThat(pending).isNotNull();
        UUID transaction=(UUID)pending.getAttribute(ProtectionSessionState.TRANSACTION);
        assertThat(transaction).isNotNull();
        mfaLimiterScopes.add("options:"+transaction);
        mfaLimiterScopes.add("verify:"+transaction);
        mfaLimiterScopes.add("finish:"+transaction);

        if(!ownerAuthenticatorEnrolled) {
            var registration=mvc.perform(request(post("/api/v1/auth/mfa/webauthn/registration/options"),A)
                    .cookie(partial).header("Origin","https://"+A).header("X-CSRF-TOKEN",csrf.token()))
                .andExpect(status().isOk()).andReturn();
            var registrationOptions=json.readTree(registration.getResponse().getContentAsString());
            String registrationCredential=ownerAuthenticator.registration(
                registrationOptions.path("publicKey").toString(),A,"https://"+A,true);
            var registered=mvc.perform(request(post("/api/v1/auth/mfa/webauthn/registration/complete"),A)
                    .cookie(partial).header("Origin","https://"+A).header("X-CSRF-TOKEN",csrf.token())
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of(
                        "challengeId",registrationOptions.path("challengeId").asText(),
                        "credential",registrationCredential))))
                .andExpect(status().isNoContent()).andReturn();
            partial=cookie(registered);
            ownerAuthenticatorEnrolled=true;
        }

        var assertion=mvc.perform(request(post("/api/v1/auth/mfa/webauthn/authentication/options"),A)
                .cookie(partial).header("Origin","https://"+A).header("X-CSRF-TOKEN",csrf.token()))
            .andExpect(status().isOk()).andReturn();
        var assertionOptions=json.readTree(assertion.getResponse().getContentAsString());
        String proof=ownerAuthenticator.assertion(assertionOptions.path("publicKey").toString(),
            A,"https://"+A,true,ownerAuthenticator.nextCounter());
        var asserted=mvc.perform(request(post("/api/v1/auth/mfa/webauthn/authentication/complete"),A)
                .cookie(partial).header("Origin","https://"+A).header("X-CSRF-TOKEN",csrf.token())
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                    "challengeId",assertionOptions.path("challengeId").asText(),"credential",proof))))
            .andExpect(status().isNoContent()).andReturn();
        Cookie assured=cookie(asserted);
        Cookie authenticated=cookie(mvc.perform(request(post("/api/v1/auth/mfa/finish"),A)
                .cookie(assured).header("Origin","https://"+A).header("X-CSRF-TOKEN",csrf.token()))
            .andExpect(status().isNoContent()).andReturn());
        var refreshedCsrf=mvc.perform(request(get("/api/v1/auth/csrf"),A).cookie(authenticated))
            .andExpect(status().isOk()).andReturn();
        String currentToken=json.readTree(refreshedCsrf.getResponse().getContentAsString()).path("token").asText();
        assertThat(currentToken).isNotBlank();
        return new BrowserAuthentication(authenticated,currentToken);
    }
    private UUID prepareBillingCatalogueFixture(long priceMinorUnits,long snapshotQuantity) throws Exception {
        assertThat(fixtures.queryForObject("SELECT current_database()",String.class)).isEqualTo("hich_erp_test");
        assertThat(fixtures.queryForObject("SELECT current_user",String.class)).isEqualTo("hich_migrator_test");
        billingCatalogFixtureLock=fixtures.getDataSource().getConnection();
        try(var statement=billingCatalogFixtureLock.createStatement();
            var result=statement.executeQuery("SELECT pg_catalog.pg_advisory_lock("
                +BILLING_CATALOG_FIXTURE_LOCK+"::bigint)")) {
            result.next();
        }
        billingProductId=fixtures.queryForObject(
            "SELECT id FROM platform.catalog_products WHERE code='mobile_shop'",UUID.class);
        billingPlanFamilyId=fixtures.queryForObject("""
            SELECT id FROM platform.catalog_plan_families
            WHERE product_id=? AND code='plus'
            """,UUID.class,billingProductId);
        recoverAbandonedBillingCatalogueFixtures();

        assertThat(fixtures.queryForObject("""
            SELECT provisioning_supported FROM platform.catalog_products WHERE id=?
            """,Boolean.class,billingProductId)).isFalse();
        originalProductProvisioningSupported=false;
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.catalog_support_tiers WHERE code=?
            """,Long.class,BILLING_FIXTURE_SUPPORT_TIER)).isZero();
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.catalog_features WHERE code=?
            """,Long.class,BILLING_FIXTURE_FEATURE)).isZero();
        fixtures.update("""
            INSERT INTO platform.catalog_support_tiers(code,display_name,description,enabled)
            VALUES(?,?,?,true)
            """,BILLING_FIXTURE_SUPPORT_TIER,"Stage 02 test support","Synthetic integration fixture");
        assertThat(fixtures.queryForObject("""
            SELECT enabled AND display_name='Stage 02 test support'
                AND description='Synthetic integration fixture'
            FROM platform.catalog_support_tiers WHERE code=?
            """,Boolean.class,BILLING_FIXTURE_SUPPORT_TIER)).isTrue();
        fixtures.update("""
            INSERT INTO platform.catalog_features(
                code,product_id,display_name,description,value_type,unit_code,
                minimum_value,maximum_value,implementation_status)
            VALUES(?,?,?,'Synthetic integration fixture','QUANTITY','seats',0,100,'IMPLEMENTED')
            """,BILLING_FIXTURE_FEATURE,billingProductId,"Stage 02 snapshot fixture");
        assertThat(fixtures.queryForObject("""
            SELECT product_id=? AND implementation_status='IMPLEMENTED'
                AND value_type='QUANTITY' AND unit_code='seats'
            FROM platform.catalog_features WHERE code=?
            """,Boolean.class,billingProductId,BILLING_FIXTURE_FEATURE)).isTrue();
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.catalog_plan_versions
            WHERE plan_family_id=? AND state='PUBLISHED'
            """,Long.class,billingPlanFamilyId)).isZero();

        UUID initialVersion=createBillingDraftVersion(priceMinorUnits,snapshotQuantity);
        setBillingProductProvisioning(true);
        publishBillingDraft(initialVersion);
        return initialVersion;
    }

    private UUID publishNextBillingVersion(long priceMinorUnits,long snapshotQuantity) {
        assertThat(fixtures.update("""
            UPDATE platform.catalog_plan_versions SET state='RETIRED'
            WHERE id=? AND state='PUBLISHED'
            """,billingFixturePlanVersion)).isEqualTo(1);
        UUID next=createBillingDraftVersion(priceMinorUnits,snapshotQuantity);
        publishBillingDraft(next);
        return next;
    }

    private UUID createBillingDraftVersion(long priceMinorUnits,long snapshotQuantity) {
        int nextVersion=fixtures.queryForObject("""
            SELECT COALESCE(max(version_number),0)+1
            FROM platform.catalog_plan_versions WHERE plan_family_id=?
            """,Integer.class,billingPlanFamilyId);
        UUID versionId=UUID.randomUUID();
        String fixtureDigest=BILLING_FIXTURE_DIGEST_PREFIX
            +UUID.randomUUID().toString().replace("-","")+"0".repeat(24);
        fixtures.update("""
            INSERT INTO platform.catalog_plan_versions(
                id,plan_family_id,version_number,state,idempotency_digest,
                price_minor_units,currency_code,billing_period_days,
                employee_unlimited,storage_unlimited,support_tier_code)
            VALUES(?,?,?,'DRAFT',?,?,'LKR',30,true,true,?)
            """,versionId,billingPlanFamilyId,nextVersion,fixtureDigest,
            priceMinorUnits,BILLING_FIXTURE_SUPPORT_TIER);
        billingFixturePlanVersion=versionId;
        fixtures.update("""
            INSERT INTO platform.catalog_plan_features(
                plan_version_id,feature_id,quantity_value)
            SELECT ?,id,? FROM platform.catalog_features WHERE code=?
            """,versionId,snapshotQuantity,BILLING_FIXTURE_FEATURE);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.catalog_plan_features WHERE plan_version_id=?
            """,Long.class,versionId)).isEqualTo(1L);
        return versionId;
    }

    private void publishBillingDraft(UUID versionId) {
        assertThat(fixtures.update("""
            UPDATE platform.catalog_plan_versions SET state='PUBLISHED'
            WHERE id=? AND state='DRAFT'
            """,versionId)).isEqualTo(1);
        assertThat(fixtures.queryForObject("""
            SELECT state='PUBLISHED' AND published_at IS NOT NULL
            FROM platform.catalog_plan_versions WHERE id=?
            """,Boolean.class,versionId)).isTrue();
    }

    private void recoverAbandonedBillingCatalogueFixtures() {
        var stale=fixtures.query("""
            SELECT id FROM platform.catalog_plan_versions
            WHERE plan_family_id=? AND idempotency_digest LIKE ?
            """,(row,index)->row.getObject("id",UUID.class),
            billingPlanFamilyId,BILLING_FIXTURE_DIGEST_PREFIX+"%");
        boolean provisionable=fixtures.queryForObject("""
            SELECT provisioning_supported FROM platform.catalog_products WHERE id=?
            """,Boolean.class,billingProductId);
        if(provisionable&&stale.isEmpty()) {
            throw new IllegalStateException("Test catalogue product has unexpected provisioning state");
        }
        originalProductProvisioningSupported=false;
        removeMarkedBillingCatalogueFixtures(false);
    }

    private void cleanupOwnedPaymentTransactions() {
        if(fixtures==null||account==null||ownedBillingOrders.isEmpty())return;
        // Migrator-only fixture cleanup after assertions, never payment execution.
        // Transactional DDL ensures failure rolls back both deletion and trigger state.
        new org.springframework.transaction.support.TransactionTemplate(
            new org.springframework.jdbc.datasource.DataSourceTransactionManager(fixtures.getDataSource()))
            .executeWithoutResult(transaction -> {
                fixtures.execute("ALTER TABLE billing.payment_transactions "
                    +"DISABLE TRIGGER billing_payment_transactions_immutable");
                fixtures.execute("ALTER TABLE billing.payhere_retrieval_evidence DISABLE TRIGGER billing_payhere_retrieval_immutable");
                try {
                    for(UUID orderId:ownedBillingOrders) {
                        fixtures.update("""
                            DELETE FROM billing.payment_transactions t
                            USING billing.orders o
                            WHERE t.order_id=o.id AND o.id=? AND o.account_id=?
                              AND o.company_id=?
                            """,orderId,account,companyA);
                        fixtures.update("DELETE FROM billing.payhere_retrieval_evidence e USING billing.payment_attempts a,billing.orders o WHERE e.attempt_id=a.id AND a.order_id=o.id AND o.id=? AND o.account_id=? AND o.company_id=?",orderId,account,companyA);
                    }
                } finally {
                    fixtures.execute("ALTER TABLE billing.payhere_retrieval_evidence ENABLE TRIGGER billing_payhere_retrieval_immutable");
                    fixtures.execute("ALTER TABLE billing.payment_transactions "
                        +"ENABLE TRIGGER billing_payment_transactions_immutable");
                }
            });
    }

    private void cleanupOwnedBillingOrders() {
        if(fixtures==null||account==null)return;
        if(billingFixtureOrder!=null)ownedBillingOrders.add(billingFixtureOrder);
        ownedBillingOrders.addAll(fixtures.query("""
            SELECT id FROM billing.orders WHERE account_id=? AND company_id IN (?,?)
            """,(row,index)->row.getObject("id",UUID.class),account,companyA,companyB));
        for(UUID orderId:ownedBillingOrders) {
            fixtures.update("DELETE FROM billing.financial_audit_details WHERE order_id=?",orderId);
            fixtures.update("""
                DELETE FROM platform.notification_deliveries
                WHERE account_id=? AND company_id IN (?,?)
                  AND (event_id=? OR template_parameters->>'orderId'=?)
                """,account,companyA,companyB,orderId,orderId.toString());
        }
        fixtures.update("""
            DELETE FROM billing.payhere_notification_receipts
            WHERE attempt_id IN (SELECT a.id FROM billing.payment_attempts a
                JOIN billing.orders o ON o.id=a.order_id WHERE o.account_id=? AND o.company_id IN (?,?))
            """,account,companyA,companyB);
        for(String eventId:ownedPaymentEventIds) {
            fixtures.update("DELETE FROM billing.payment_event_receipts WHERE event_id=?",eventId);
        }
        fixtures.update("""
            DELETE FROM billing.payment_event_receipts
            WHERE attempt_id IN (
                SELECT id FROM billing.payment_attempts
                WHERE order_id IN (
                    SELECT id FROM billing.orders
                    WHERE account_id=? AND company_id IN (?,?)))
            """,account,companyA,companyB);
        fixtures.update("DELETE FROM billing.order_idempotency WHERE account_id=? AND company_id IN (?,?)",
            account,companyA,companyB);
        fixtures.update("""
            DELETE FROM billing.payment_attempt_idempotency
            WHERE account_id=? AND company_id IN (?,?)
            """,account,companyA,companyB);
        fixtures.update("""
            DELETE FROM billing.payment_attempts
            WHERE order_id IN (
                SELECT id FROM billing.orders WHERE account_id=? AND company_id IN (?,?))
            """,account,companyA,companyB);
        fixtures.update("DELETE FROM billing.orders WHERE account_id=? AND company_id IN (?,?)",
            account,companyA,companyB);
    }

    private void cleanupBillingCatalogueFixture() {
        if(fixtures==null||billingCatalogFixtureLock==null||billingPlanFamilyId==null)return;
        if(originalProductProvisioningSupported!=null) {
            removeMarkedBillingCatalogueFixtures(originalProductProvisioningSupported);
        }
    }

    private void removeMarkedBillingCatalogueFixtures(boolean restoreProvisioningFlag) {
        new org.springframework.transaction.support.TransactionTemplate(
            new org.springframework.jdbc.datasource.DataSourceTransactionManager(fixtures.getDataSource()))
            .executeWithoutResult(transaction->{
                fixtures.execute("ALTER TABLE platform.catalog_plan_versions "
                    +"DISABLE TRIGGER catalog_plan_versions_immutable");
                fixtures.execute("ALTER TABLE platform.catalog_plan_features "
                    +"DISABLE TRIGGER catalog_plan_features_controlled_mutation");
                try {
                    fixtures.update("""
                        DELETE FROM billing.financial_audit_details
                        WHERE order_id IN (
                            SELECT id FROM billing.orders
                            WHERE plan_version_id IN (
                                SELECT id FROM platform.catalog_plan_versions
                                WHERE plan_family_id=? AND idempotency_digest LIKE ?))
                        """,billingPlanFamilyId,BILLING_FIXTURE_DIGEST_PREFIX+"%");
                    fixtures.update("""
                        DELETE FROM billing.payhere_notification_receipts WHERE attempt_id IN (
                            SELECT a.id FROM billing.payment_attempts a JOIN billing.orders o ON o.id=a.order_id
                            JOIN platform.catalog_plan_versions p ON p.id=o.plan_version_id
                            WHERE p.plan_family_id=? AND p.idempotency_digest LIKE ?)
                        """,billingPlanFamilyId,BILLING_FIXTURE_DIGEST_PREFIX+"%");
                    fixtures.update("""
                        DELETE FROM billing.payment_event_receipts
                        WHERE attempt_id IN (
                            SELECT pa.id FROM billing.payment_attempts pa
                            WHERE pa.order_id IN (
                                SELECT id FROM billing.orders
                                WHERE plan_version_id IN (
                                    SELECT id FROM platform.catalog_plan_versions
                                    WHERE plan_family_id=? AND idempotency_digest LIKE ?)))
                        """,billingPlanFamilyId,BILLING_FIXTURE_DIGEST_PREFIX+"%");
                    fixtures.update("""
                        DELETE FROM billing.payment_attempt_idempotency
                        WHERE order_id IN (
                                SELECT id FROM billing.orders
                                WHERE plan_version_id IN (
                                    SELECT id FROM platform.catalog_plan_versions
                                    WHERE plan_family_id=? AND idempotency_digest LIKE ?))
                        """,billingPlanFamilyId,BILLING_FIXTURE_DIGEST_PREFIX+"%");
                    fixtures.update("""
                        DELETE FROM billing.payment_attempts
                        WHERE order_id IN (
                            SELECT id FROM billing.orders
                            WHERE plan_version_id IN (
                                SELECT id FROM platform.catalog_plan_versions
                                WHERE plan_family_id=? AND idempotency_digest LIKE ?))
                        """,billingPlanFamilyId,BILLING_FIXTURE_DIGEST_PREFIX+"%");
                    fixtures.update("""
                        DELETE FROM platform.notification_deliveries
                        WHERE event_id IN (
                            SELECT id FROM billing.orders
                            WHERE plan_version_id IN (
                                SELECT id FROM platform.catalog_plan_versions
                                WHERE plan_family_id=? AND idempotency_digest LIKE ?))
                           OR template_parameters->>'orderId' IN (
                            SELECT id::text FROM billing.orders
                            WHERE plan_version_id IN (
                                SELECT id FROM platform.catalog_plan_versions
                                WHERE plan_family_id=? AND idempotency_digest LIKE ?))
                        """,billingPlanFamilyId,BILLING_FIXTURE_DIGEST_PREFIX+"%",
                        billingPlanFamilyId,BILLING_FIXTURE_DIGEST_PREFIX+"%");
                    fixtures.update("""
                        DELETE FROM billing.order_idempotency
                        WHERE order_id IN (
                            SELECT id FROM billing.orders
                            WHERE plan_version_id IN (
                                SELECT id FROM platform.catalog_plan_versions
                                WHERE plan_family_id=? AND idempotency_digest LIKE ?))
                        """,billingPlanFamilyId,BILLING_FIXTURE_DIGEST_PREFIX+"%");
                    fixtures.update("""
                        DELETE FROM billing.orders
                        WHERE plan_version_id IN (
                            SELECT id FROM platform.catalog_plan_versions
                            WHERE plan_family_id=? AND idempotency_digest LIKE ?)
                        """,billingPlanFamilyId,BILLING_FIXTURE_DIGEST_PREFIX+"%");
                    fixtures.update("""
                        DELETE FROM platform.catalog_plan_features
                        WHERE plan_version_id IN (
                            SELECT id FROM platform.catalog_plan_versions
                            WHERE plan_family_id=? AND idempotency_digest LIKE ?)
                        """,billingPlanFamilyId,BILLING_FIXTURE_DIGEST_PREFIX+"%");
                    fixtures.update("""
                        DELETE FROM platform.catalog_plan_versions
                        WHERE plan_family_id=? AND idempotency_digest LIKE ?
                        """,billingPlanFamilyId,BILLING_FIXTURE_DIGEST_PREFIX+"%");
                } finally {
                    fixtures.execute("ALTER TABLE platform.catalog_plan_features "
                        +"ENABLE TRIGGER catalog_plan_features_controlled_mutation");
                    fixtures.execute("ALTER TABLE platform.catalog_plan_versions "
                        +"ENABLE TRIGGER catalog_plan_versions_immutable");
                }
                fixtures.update("""
                    DELETE FROM platform.catalog_features
                    WHERE code=? AND description='Synthetic integration fixture'
                    """,BILLING_FIXTURE_FEATURE);
                fixtures.update("""
                    DELETE FROM platform.catalog_support_tiers
                    WHERE code=? AND description='Synthetic integration fixture'
                    """,BILLING_FIXTURE_SUPPORT_TIER);
                setBillingProductProvisioning(restoreProvisioningFlag);
            });
    }

    private void setBillingProductProvisioning(boolean provisioningSupported) {
        new org.springframework.transaction.support.TransactionTemplate(
            new org.springframework.jdbc.datasource.DataSourceTransactionManager(fixtures.getDataSource()))
            .executeWithoutResult(transaction->{
                fixtures.execute("ALTER TABLE platform.catalog_products "
                    +"DISABLE TRIGGER catalog_products_controlled_mutation");
                try {
                    assertThat(fixtures.update("""
                        UPDATE platform.catalog_products SET provisioning_supported=? WHERE id=?
                        """,provisioningSupported,billingProductId)).isEqualTo(1);
                } finally {
                    fixtures.execute("ALTER TABLE platform.catalog_products "
                        +"ENABLE TRIGGER catalog_products_controlled_mutation");
                }
            });
    }

    private void installBillingAuditFailureHook() {
        String suffix=UUID.randomUUID().toString().replace("-","");
        rollbackFunctionName="test_billing_audit_failure_"+suffix;
        rollbackTriggerName="test_billing_audit_failure_"+suffix;
        fixtures.execute("""
            CREATE FUNCTION billing.%s() RETURNS trigger
            LANGUAGE plpgsql SET search_path=pg_catalog AS $$
            BEGIN
                IF NEW.account_id='%s'::uuid AND NEW.operation='CREATE_ORDER' THEN
                    RAISE EXCEPTION USING ERRCODE='P0001',MESSAGE='Synthetic billing rollback test';
                END IF;
                RETURN NEW;
            END;
            $$
            """.formatted(rollbackFunctionName,account));
        fixtures.execute("""
            CREATE TRIGGER %s BEFORE INSERT ON billing.financial_audit_details
            FOR EACH ROW EXECUTE FUNCTION billing.%s()
            """.formatted(rollbackTriggerName,rollbackFunctionName));
    }

    private void installPaymentEventAuditFailureHook(UUID orderId) {
        String suffix=UUID.randomUUID().toString().replace("-","");
        rollbackFunctionName="test_payment_audit_failure_"+suffix;
        rollbackTriggerName="test_payment_audit_failure_"+suffix;
        fixtures.execute("""
            CREATE FUNCTION billing.%s() RETURNS trigger
            LANGUAGE plpgsql SET search_path=pg_catalog AS $$
            BEGIN
                IF NEW.order_id='%s'::uuid AND NEW.operation='APPLY_PAYMENT_EVENT' THEN
                    RAISE EXCEPTION USING ERRCODE='P0001',
                        MESSAGE='Synthetic payment persistence failure';
                END IF;
                RETURN NEW;
            END;
            $$
            """.formatted(rollbackFunctionName,orderId));
        fixtures.execute("""
            CREATE TRIGGER %s BEFORE INSERT ON billing.financial_audit_details
            FOR EACH ROW EXECUTE FUNCTION billing.%s()
            """.formatted(rollbackTriggerName,rollbackFunctionName));
    }

    private void removeBillingRollbackHook() {
        if(fixtures==null||rollbackTriggerName==null||rollbackFunctionName==null)return;
        fixtures.execute("DROP TRIGGER IF EXISTS "+rollbackTriggerName
            +" ON billing.financial_audit_details");
        fixtures.execute("DROP FUNCTION IF EXISTS billing."+rollbackFunctionName+"()");
        rollbackTriggerName=null;
        rollbackFunctionName=null;
    }

    private ResultActions createBillingOrder(
            BrowserAuthentication authenticated,UUID planVersion,String idempotencyKey) throws Exception {
        Cookie requestCookie=new Cookie(authenticated.cookie().getName(),authenticated.cookie().getValue());
        return mvc.perform(request(post("/api/v1/billing/orders"),A).cookie(requestCookie)
            .header("Origin","https://"+A).header("X-CSRF-TOKEN",authenticated.csrf())
            .header("Idempotency-Key",idempotencyKey)
            .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("companyId",companyA,"planVersionId",planVersion))));
    }

    private ResultActions cancelBillingOrder(
            BrowserAuthentication authenticated,UUID orderId,long expectedVersion,String idempotencyKey)
            throws Exception {
        Cookie requestCookie=new Cookie(authenticated.cookie().getName(),authenticated.cookie().getValue());
        return mvc.perform(request(post("/api/v1/billing/orders/"+orderId+"/cancel"),A)
            .cookie(requestCookie).header("Origin","https://"+A)
            .header("X-CSRF-TOKEN",authenticated.csrf()).header("Idempotency-Key",idempotencyKey)
            .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("expectedVersion",expectedVersion))));
    }

    private PaymentFixture createPaymentFixture(
            BrowserAuthentication authenticated,UUID planVersion,String keyPrefix) throws Exception {
        var created=createBillingOrder(authenticated,planVersion,
            keyPrefix+"-order-"+UUID.randomUUID().toString().replace("-",""))
            .andExpect(status().isCreated()).andReturn();
        UUID orderId=UUID.fromString(json.readTree(created.getResponse().getContentAsString())
            .path("id").asText());
        ownedBillingOrders.add(orderId);
        var started=mvc.perform(request(post("/api/v1/billing/orders/"+orderId+"/payment-attempts"),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A)
                .header("X-CSRF-TOKEN",authenticated.csrf())
                .header("Idempotency-Key",keyPrefix+"-attempt-"+UUID.randomUUID().toString().replace("-","")))
            .andExpect(status().isCreated()).andReturn();
        UUID attemptId=UUID.fromString(json.readTree(started.getResponse().getContentAsString())
            .path("id").asText());
        Session browserSession=sessions.findById(decode(authenticated.cookie()));
        var sessionContext=(SecurityContextImpl)browserSession.getAttribute("SPRING_SECURITY_CONTEXT");
        SessionGrant grant=(SessionGrant)sessionContext.getAuthentication().getPrincipal();
        String reference=billingPayments.getAttempt(grant,companyA,orderId,attemptId)
            .providerOrderReference();
        return new PaymentFixture(orderId,attemptId,reference);
    }

    private ResultActions startPaymentRequest(
            BrowserAuthentication authenticated,UUID orderId,String idempotencyKey) throws Exception {
        return mvc.perform(request(post("/api/v1/billing/orders/"+orderId+"/payment-attempts"),A)
            .cookie(authenticated.cookie()).header("Origin","https://"+A)
            .header("X-CSRF-TOKEN",authenticated.csrf())
            .header("Idempotency-Key",idempotencyKey));
    }

    private UUID claimOnce(
            UUID workerId,java.util.concurrent.CountDownLatch ready,
            java.util.concurrent.CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if(!start.await(10,java.util.concurrent.TimeUnit.SECONDS))
            throw new IllegalStateException("Concurrent worker claim start timed out");
        return paymentEventRepository.claim(workerId,1).isEmpty()?null:workerId;
    }

    private SimulatorPaymentGateway.SignedPaymentEvent signPaymentEvent(
            String eventId,String reference,String transaction,java.math.BigDecimal amount,
            String currency,String state) {
        return signPaymentEvent(eventId,Instant.now(),reference,transaction,amount,currency,state);
    }

    private SimulatorPaymentGateway.SignedPaymentEvent signPaymentEvent(
            String eventId,Instant issuedAt,String reference,String transaction,
            java.math.BigDecimal amount,String currency,String state) {
        ownedPaymentEventIds.add(eventId);
        return PaymentEventTestSigner.sign(paymentEventAuthenticator,json,eventId,issuedAt,
            reference,transaction,amount,currency,state);
    }

    private PaymentEventWorker scriptedWorker(
            Map<String,PaymentGateway.RetrievalResult> retrievals) {
        return new PaymentEventWorker(paymentEventRepository,new PaymentGateway() {
            @Override public String providerCode() { return "INTERNAL_SIMULATOR"; }
            @Override public String environment() { return "TEST"; }
            @Override public CheckoutResult initiate(CheckoutRequest request) {
                throw new UnsupportedOperationException("The scripted worker does not initiate checkout");
            }
            @Override public RetrievalResult retrieve(String providerOrderReference) {
                PaymentGateway.RetrievalResult result=retrievals.get(providerOrderReference);
                if(result==null)throw new IllegalStateException("Missing scripted provider retrieval");
                return result;
            }
        });
    }

    private static PaymentGateway.RetrievalResult retrieval(
            String provider,String environment,String reference,String transaction,
            java.math.BigDecimal amount,String currency,String state) {
        return new PaymentGateway.RetrievalResult(provider,environment,reference,transaction,
            amount,currency,state,"0".repeat(64));
    }

    private static String exceptionSummary(Exception error) {
        if(error==null)return "none";
        var summary=new StringBuilder();
        for(Throwable cause=error;cause!=null;cause=cause.getCause()) {
            if(summary.length()>0)summary.append(" <- ");
            summary.append(cause.getClass().getSimpleName()).append(':').append(cause.getMessage());
            if(cause instanceof java.sql.SQLException sql) {
                summary.append(" [sqlState=").append(sql.getSQLState()).append(']');
            }
        }
        return summary.toString();
    }

    private SessionGrant ownerGrant(BrowserAuthentication authenticated) {
        Session browserSession=sessions.findById(decode(authenticated.cookie()));
        var sessionContext=(SecurityContextImpl)browserSession.getAttribute("SPRING_SECURITY_CONTEXT");
        return (SessionGrant)sessionContext.getAuthentication().getPrincipal();
    }

    private void assertOrderState(
            BrowserAuthentication authenticated,UUID orderId,String expectedState) throws Exception {
        mvc.perform(request(get("/api/v1/billing/orders/"+orderId),A)
                .cookie(authenticated.cookie()).header("Origin","https://"+A))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value(expectedState));
    }

    private void assertBillingCreateEffects(UUID orderId,String idempotencyKey,long expectedCount) {
        String digest=com.saaserp.erp.platform.billing.application.BillingService
            .digestIdempotencyKey(idempotencyKey);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.order_idempotency
            WHERE account_id=? AND company_id=? AND operation='CREATE_ORDER'
              AND idempotency_digest=? AND order_id=?
            """,Long.class,account,companyA,digest,orderId)).isEqualTo(expectedCount);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM billing.financial_audit_details
            WHERE order_id=? AND operation='CREATE_ORDER' AND resulting_state='PENDING_PAYMENT'
            """,Long.class,orderId)).isEqualTo(expectedCount);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.security_audit_events
            WHERE actor_id=? AND company_id=? AND action='BILLING_ORDER_CREATED'
              AND target_type='BILLING_ORDER' AND target_id=?
            """,Long.class,account,companyA,orderId.toString())).isEqualTo(expectedCount);
        assertThat(fixtures.queryForObject("""
            SELECT count(*) FROM platform.notification_deliveries
            WHERE event_id=? AND account_id=? AND company_id=? AND kind='BILLING_ORDER_CREATED'
            """,Long.class,orderId,account,companyA)).isEqualTo(expectedCount);
    }

    private static String creationFailure(MvcResult result) {
        StringBuilder message=new StringBuilder("Order creation response: ")
            .append(result.getResponse().getStatus());
        for(Throwable cause=result.getResolvedException();cause!=null;cause=cause.getCause()) {
            message.append(" | ").append(cause.getClass().getName()).append(": ").append(cause.getMessage());
        }
        return message.toString();
    }

    private UUID seedBillingOrder(UUID orderCompany,boolean expired) {
        UUID id=UUID.randomUUID();
        Instant created=Instant.now().minusSeconds(7200);
        Instant expires=expired?Instant.now().minusSeconds(3600):Instant.now().plusSeconds(3600);
        assertThat(fixtures.update("""
            INSERT INTO billing.orders(
                id,account_id,company_id,product_id,plan_family_id,plan_version_id,
                product_code,plan_code,plan_name,amount,currency,subscription_term_seconds,
                feature_snapshot,state,version,created_at,expires_at)
            SELECT ?,?,?,p.id,f.id,v.id,p.code,f.code,f.display_name,100.00,'LKR',2592000,
                '[]'::jsonb,'PENDING_PAYMENT',1,?,?
            FROM platform.catalog_products p
            JOIN platform.catalog_plan_families f ON f.product_id=p.id
            JOIN platform.catalog_plan_versions v ON v.plan_family_id=f.id
            WHERE p.code='mobile_shop' AND f.code='plus' AND v.version_number=1
            """,id,account,orderCompany,java.sql.Timestamp.from(created),java.sql.Timestamp.from(expires)))
            .isEqualTo(1);
        return id;
    }
    private Cookie authenticated() throws Exception { return cookie(login(A,csrf(A),PASSWORD).andExpect(status().isNoContent()).andReturn()); }
    private Csrf csrf(String host) throws Exception {
        var result = mvc.perform(request(get("/api/v1/auth/csrf"),host)).andExpect(status().isOk()).andReturn();
        return new Csrf(cookie(result),json.readTree(result.getResponse().getContentAsString()).get("token").asText());
    }
    private ResultActions login(String host, Csrf csrf, String suppliedPassword) throws Exception {
        return mvc.perform(form("/api/v1/auth/login",host).cookie(csrf.cookie()).header("X-CSRF-TOKEN",csrf.token())
            .param("email",email).param("password",suppliedPassword));
    }
    private MockHttpServletRequestBuilder form(String path, String host) {
        return request(post(path),host).header("Origin","https://"+host).contentType("application/x-www-form-urlencoded");
    }
    private MockHttpServletRequestBuilder request(MockHttpServletRequestBuilder builder, String host) {
        return builder.secure(true).header("Host",host).with(req -> {
            req.setServerName(host); req.setRemoteAddr(source); req.setServletPath(req.getRequestURI()); return req;
        });
    }
    private Cookie cookie(MvcResult result) {
        String value = result.getResponse().getHeaders("Set-Cookie").stream().filter(s -> s.startsWith("__Host-HICHSESSION="))
            .findFirst().orElseThrow().split(";",2)[0].substring("__Host-HICHSESSION=".length());
        var cookie = new Cookie("__Host-HICHSESSION",value); ownedSessions.add(decode(cookie)); return cookie;
    }
    private static String decode(Cookie cookie) { return new String(Base64.getDecoder().decode(cookie.getValue()),StandardCharsets.UTF_8); }
    private record Csrf(Cookie cookie, String token) { }
}
