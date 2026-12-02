package com.saaserp.erp.platform.billing;

import com.saaserp.erp.platform.authorization.application.AuthorizationService;
import com.saaserp.erp.platform.billing.application.BillingRepository;
import com.saaserp.erp.platform.billing.application.BillingService;
import com.saaserp.erp.platform.billing.domain.BillingOrder;
import com.saaserp.erp.platform.billing.domain.BillingOrderState;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BillingServiceTest {
    private static final UUID COMPANY = UUID.randomUUID();
    private static final UUID ACCOUNT = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();
    private static final SessionGrant ACTOR = new SessionGrant(
        UUID.randomUUID(), ACCOUNT, COMPANY, "a.test",
        1, 1, 1, Instant.parse("2026-12-01T00:00:00Z"), false);

    @Test
    void validConfiguredOrderUsesServerDerivedPlanAndExpiry() {
        AuthorizationService authorization = mock(AuthorizationService.class);
        BillingRepository repository = mock(BillingRepository.class);
        BillingService service = service(authorization, repository, "100000");
        UUID orderId = UUID.randomUUID();
        BillingOrder order = order(orderId);
        when(repository.createOrder(eq(ACTOR), eq(COMPANY), eq(PLAN),
            anyString(), anyString(), eq(100000L), any())).thenReturn(orderId);
        when(repository.getOrder(ACTOR, COMPANY, orderId)).thenReturn(Optional.of(order));

        BillingOrder result = service.createOrder(ACTOR, COMPANY, PLAN, "idempotency-key-123");

        assertThat(result).isEqualTo(order);
        verify(repository).createOrder(eq(ACTOR), eq(COMPANY), eq(PLAN),
            anyString(), anyString(), eq(100000L), any());
    }

    @Test
    void missingDevelopmentLimitFailsClosedBeforeRepository() {
        AuthorizationService authorization = mock(AuthorizationService.class);
        BillingRepository repository = mock(BillingRepository.class);
        BillingService service = service(authorization, repository, "");

        assertThatThrownBy(() -> service.createOrder(
            ACTOR, COMPANY, PLAN, "idempotency-key-123"))
            .isInstanceOf(BillingService.BillingUnavailable.class);
        verifyNoInteractions(repository);
    }

    @Test
    void invalidIdempotencyKeyIsRejectedBeforeRepository() {
        AuthorizationService authorization = mock(AuthorizationService.class);
        BillingRepository repository = mock(BillingRepository.class);
        BillingService service = service(authorization, repository, "100000");

        assertThatIllegalArgumentException()
            .isThrownBy(() -> service.createOrder(ACTOR, COMPANY, PLAN, "../bad"));
        verifyNoInteractions(repository);
    }

    @Test
    void crossCompanyPurchaseIsDeniedBeforeRepository() {
        AuthorizationService authorization = mock(AuthorizationService.class);
        BillingRepository repository = mock(BillingRepository.class);
        BillingService service = service(authorization, repository, "100000");
        UUID forgedCompany = UUID.randomUUID();
        doThrow(new AuthorizationService.AuthorizationDenied())
            .when(authorization).requireCompany(eq(ACTOR), eq(forgedCompany), any());

        assertThatThrownBy(() -> service.createOrder(
            ACTOR, forgedCompany, PLAN, "idempotency-key-123"))
            .isInstanceOf(AuthorizationService.AuthorizationDenied.class);
        verifyNoInteractions(repository);
    }

    @Test
    void boundedPaginationIsValidatedBeforeRepository() {
        AuthorizationService authorization = mock(AuthorizationService.class);
        BillingRepository repository = mock(BillingRepository.class);
        BillingService service = service(authorization, repository, "100000");

        assertThatIllegalArgumentException()
            .isThrownBy(() -> service.listOrders(ACTOR, COMPANY, 0, 20));
        assertThatIllegalArgumentException()
            .isThrownBy(() -> service.listOrders(ACTOR, COMPANY, 1, 101));
        verifyNoInteractions(repository);
    }

    @Test
    void cancellationUsesExpectedVersionAndIdempotency() {
        AuthorizationService authorization = mock(AuthorizationService.class);
        BillingRepository repository = mock(BillingRepository.class);
        BillingService service = service(authorization, repository, "100000");
        UUID orderId = UUID.randomUUID();
        BillingOrder cancelled = order(orderId).withState(BillingOrderState.CANCELLED, 2);
        when(repository.cancelOrder(eq(ACTOR), eq(COMPANY), eq(orderId), eq(1L),
            anyString(), anyString())).thenReturn(2L);
        when(repository.getOrder(ACTOR, COMPANY, orderId)).thenReturn(Optional.of(cancelled));

        BillingOrder result = service.cancelOrder(
            ACTOR, COMPANY, orderId, 1, "cancellation-key-123");

        assertThat(result.state()).isEqualTo(BillingOrderState.CANCELLED);
        assertThat(result.version()).isEqualTo(2);
    }

    private static BillingService service(
            AuthorizationService authorization, BillingRepository repository, String limit) {
        return new BillingService(authorization, repository,
            Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC),
            limit, 24);
    }

    private static BillingOrder order(UUID id) {
        return new BillingOrder(id, ACCOUNT, COMPANY, PLAN,
            "mobile_shop", "plus", "Plus", new BigDecimal("100.00"),
            "LKR", 2592000, BillingOrderState.PENDING_PAYMENT, 1,
            Instant.parse("2026-12-01T12:00:00Z"),
            Instant.parse("2026-12-02T12:00:00Z"));
    }
}
