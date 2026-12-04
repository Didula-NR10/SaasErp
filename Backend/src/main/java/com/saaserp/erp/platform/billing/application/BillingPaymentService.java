package com.saaserp.erp.platform.billing.application;

import com.saaserp.erp.platform.authorization.application.AuthorizationService;
import com.saaserp.erp.platform.authorization.domain.Permission;
import com.saaserp.erp.platform.billing.domain.BillingPaymentAttempt;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

@Service
public class BillingPaymentService {
    private static final Permission PURCHASE = new Permission("company.billing.purchase");
    private static final Permission READ = new Permission("company.billing.read");
    private final AuthorizationService authorization;
    private final BillingPaymentRepository repository;
    private final ObjectProvider<PaymentGateway> gateways;
    private final String environment;

    public BillingPaymentService(AuthorizationService authorization,
            BillingPaymentRepository repository, ObjectProvider<PaymentGateway> gateways,
            @org.springframework.beans.factory.annotation.Value(
                "${app.billing.simulator.environment:TEST}") String environment) {
        this.authorization = Objects.requireNonNull(authorization);
        this.repository = Objects.requireNonNull(repository);
        this.gateways = Objects.requireNonNull(gateways);
        this.environment = Objects.requireNonNull(environment);
    }

    public BillingPaymentAttempt initiate(SessionGrant actor, UUID companyId, UUID orderId,
            String idempotencyKey) {
        Objects.requireNonNull(actor);
        authorization.requireCompany(actor, companyId, PURCHASE);
        if (orderId == null) throw new IllegalArgumentException("Order identifier is required");

        PaymentGateway gateway = gateways.getIfAvailable();
        if (gateway == null || !"INTERNAL_SIMULATOR".equals(gateway.providerCode())
                || !environment.equals(gateway.environment())) {
            throw new BillingService.BillingUnavailable();
        }
        String keyDigest = BillingService.digestIdempotencyKey(idempotencyKey);
        String canonical = "CREATE_PAYMENT_ATTEMPT|" + actor.accountId() + "|"
            + companyId + "|" + orderId + "|" + gateway.providerCode() + "|" + environment;
        String requestDigest = sha256(canonical);
        String providerReference = "sim-" + UUID.randomUUID();
        BillingPaymentRepository.Reservation reservation = repository.reserve(
            actor, companyId, orderId, keyDigest, requestDigest, environment, providerReference);
        BillingPaymentAttempt attempt = reservation.attempt();
        if (!reservation.createdNew()) return attempt;

        try {
            PaymentGateway.CheckoutResult result = gateway.initiate(
                new PaymentGateway.CheckoutRequest(
                    providerReference, attempt.amount(), attempt.currency()));
            repository.finishCheckout(attempt, result.state(), result.outcome());
        } catch (PaymentGateway.OutcomeUnknown uncertain) {
            repository.finishCheckout(attempt, "UNKNOWN", "UNCERTAIN");
        }
        return repository.getAttempt(actor, companyId, orderId, attempt.id())
            .orElseThrow(BillingService.BillingUnavailable::new);
    }

    public BillingPaymentAttempt getAttempt(
            SessionGrant actor, UUID companyId, UUID orderId, UUID attemptId) {
        authorization.requireCompany(actor, companyId, READ);
        if (orderId == null || attemptId == null) {
            throw new IllegalArgumentException("Payment attempt identifiers are required");
        }
        return repository.getAttempt(actor, companyId, orderId, attemptId)
            .orElseThrow(BillingService.BillingOrderNotFound::new);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 is unavailable", unavailable);
        }
    }
}
