package com.saaserp.erp.platform.billing.application;

import com.saaserp.erp.platform.authorization.application.AuthorizationService;
import com.saaserp.erp.platform.authorization.domain.Permission;
import com.saaserp.erp.platform.billing.domain.BillingMoney;
import com.saaserp.erp.platform.billing.domain.BillingOrder;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class BillingService {
    private static final Permission PURCHASE = new Permission("company.billing.purchase");
    private static final Permission READ = new Permission("company.billing.read");
    private static final Permission CANCEL = new Permission("company.billing.cancel");

    private final AuthorizationService authorization;
    private final BillingRepository repository;
    private final Clock clock;
    private final Long configuredLimitMinorUnits;
    private final Duration orderLifetime;

    public BillingService(AuthorizationService authorization, BillingRepository repository,
            Clock clock,
            @Value("${app.billing.order-limit-minor-units:}") String configuredLimitMinorUnits,
            @Value("${app.billing.order-expiry-hours:24}") int orderExpiryHours) {
        this.authorization = Objects.requireNonNull(authorization);
        this.repository = Objects.requireNonNull(repository);
        this.clock = Objects.requireNonNull(clock);
        this.configuredLimitMinorUnits = parseLimit(configuredLimitMinorUnits);
        if (orderExpiryHours < 1 || orderExpiryHours > 720) {
            throw new IllegalStateException("Invalid billing order expiry configuration");
        }
        this.orderLifetime = Duration.ofHours(orderExpiryHours);
    }

    public BillingOrder createOrder(SessionGrant actor, UUID companyId, UUID planVersionId,
            String idempotencyKey) {
        Objects.requireNonNull(actor);
        authorization.requireCompany(actor, companyId, PURCHASE);
        if (configuredLimitMinorUnits == null) {
            throw new BillingUnavailable();
        }
        if (planVersionId == null) {
            throw new IllegalArgumentException("Plan version is required");
        }
        String idempotencyDigest = digestIdempotencyKey(idempotencyKey);
        String canonical = "CREATE_ORDER|" + actor.accountId() + "|" + companyId + "|" + planVersionId;
        String canonicalDigest = sha256(canonical);
        UUID orderId = repository.createOrder(actor, companyId, planVersionId, idempotencyDigest,
            canonicalDigest, configuredLimitMinorUnits, clock.instant().plus(orderLifetime));
        return repository.getOrder(actor, companyId, orderId)
            .orElseThrow(BillingUnavailable::new);
    }

    public BillingOrder getOrder(SessionGrant actor, UUID companyId, UUID orderId) {
        authorization.requireCompany(actor, companyId, READ);
        if (orderId == null) throw new IllegalArgumentException("Order identifier is required");
        return repository.getOrder(actor, companyId, orderId)
            .orElseThrow(BillingOrderNotFound::new);
    }

    public BillingRepository.Page<BillingOrder> listOrders(
            SessionGrant actor, UUID companyId, int page, int size) {
        authorization.requireCompany(actor, companyId, READ);
        if (page < 1 || size < 1 || size > 100 || ((long) page - 1) * size > 10000) {
            throw new IllegalArgumentException("Invalid billing page");
        }
        return repository.listCompanyOrders(actor, companyId, page, size);
    }

    public BillingOrder cancelOrder(SessionGrant actor, UUID companyId, UUID orderId,
            long expectedVersion, String idempotencyKey) {
        authorization.requireCompany(actor, companyId, CANCEL);
        if (orderId == null || expectedVersion < 1) {
            throw new IllegalArgumentException("Invalid cancellation");
        }
        String idempotencyDigest = digestIdempotencyKey(idempotencyKey);
        String canonical = "CANCEL_ORDER|" + actor.accountId() + "|" + companyId + "|"
            + orderId + "|" + expectedVersion;
        long resultingVersion = repository.cancelOrder(actor, companyId, orderId, expectedVersion,
            idempotencyDigest, sha256(canonical));
        if (resultingVersion < 1) throw new BillingConflict();
        return repository.getOrder(actor, companyId, orderId)
            .orElseThrow(BillingUnavailable::new);
    }

    public static String digestIdempotencyKey(String key) {
        if (key == null || key.length() < 16 || key.length() > 128
                || !key.matches("[A-Za-z0-9._~-]+")) {
            throw new IllegalArgumentException("Invalid idempotency key");
        }
        return sha256(key);
    }

    private static Long parseLimit(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            long limit = Long.parseLong(value.trim());
            if (limit <= 0 || limit > BillingMoney.SCHEMA_MAX_MINOR_UNITS) {
                throw new IllegalStateException("Invalid billing order limit");
            }
            return limit;
        } catch (NumberFormatException invalid) {
            throw new IllegalStateException("Invalid billing order limit", invalid);
        }
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 is unavailable", unavailable);
        }
    }

    public static final class BillingUnavailable extends RuntimeException { }
    public static final class BillingOrderNotFound extends RuntimeException { }
    public static final class BillingConflict extends RuntimeException { }
}
