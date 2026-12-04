package com.saaserp.erp.platform.billing;

import com.saaserp.erp.platform.authorization.application.AuthorizationService;
import com.saaserp.erp.platform.billing.application.BillingPaymentRepository;
import com.saaserp.erp.platform.billing.application.BillingPaymentService;
import com.saaserp.erp.platform.billing.application.BillingService;
import com.saaserp.erp.platform.billing.application.PaymentGateway;
import com.saaserp.erp.platform.billing.domain.BillingPaymentAttempt;
import com.saaserp.erp.platform.billing.domain.PaymentAttemptState;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BillingPaymentServiceTest {
    private static final UUID ACCOUNT = UUID.randomUUID();
    private static final UUID COMPANY = UUID.randomUUID();
    private static final UUID ORDER = UUID.randomUUID();
    private static final UUID ATTEMPT = UUID.randomUUID();
    private static final SessionGrant ACTOR = new SessionGrant(
        UUID.randomUUID(), ACCOUNT, COMPANY, "billing.test", 1, 1, 1,
        Instant.parse("2026-12-01T00:00:00Z"), false);

    @Test
    void reservesBeforeExternalCheckoutAndRecordsProviderOutcome() {
        AuthorizationService authorization = mock(AuthorizationService.class);
        BillingPaymentRepository repository = mock(BillingPaymentRepository.class);
        ObjectProvider<PaymentGateway> providers = mock(ObjectProvider.class);
        PaymentGateway gateway = mock(PaymentGateway.class);
        BillingPaymentAttempt reserved = attempt(PaymentAttemptState.CHECKOUT_PENDING, 1);
        BillingPaymentAttempt pending = attempt(PaymentAttemptState.PENDING, 2);
        when(providers.getIfAvailable()).thenReturn(gateway);
        when(gateway.providerCode()).thenReturn("INTERNAL_SIMULATOR");
        when(gateway.environment()).thenReturn("TEST");
        when(repository.reserve(eq(ACTOR), eq(COMPANY), eq(ORDER), anyString(),
            anyString(), eq("TEST"), anyString()))
            .thenReturn(new BillingPaymentRepository.Reservation(reserved, true));
        when(gateway.initiate(any())).thenReturn(
            new PaymentGateway.CheckoutResult("PENDING", "ACCEPTED"));
        when(repository.getAttempt(ACTOR, COMPANY, ORDER, ATTEMPT))
            .thenReturn(Optional.of(pending));

        BillingPaymentService service = new BillingPaymentService(
            authorization, repository, providers, "TEST");

        assertThat(service.initiate(ACTOR, COMPANY, ORDER, "payment-key-123456"))
            .isEqualTo(pending);
        verify(gateway).initiate(any());
        verify(repository).finishCheckout(reserved, "PENDING", "ACCEPTED");
    }

    @Test
    void idempotentReservationDoesNotCallGatewayAgain() {
        AuthorizationService authorization = mock(AuthorizationService.class);
        BillingPaymentRepository repository = mock(BillingPaymentRepository.class);
        ObjectProvider<PaymentGateway> providers = mock(ObjectProvider.class);
        PaymentGateway gateway = mock(PaymentGateway.class);
        BillingPaymentAttempt existing = attempt(PaymentAttemptState.PENDING, 2);
        when(providers.getIfAvailable()).thenReturn(gateway);
        when(gateway.providerCode()).thenReturn("INTERNAL_SIMULATOR");
        when(gateway.environment()).thenReturn("TEST");
        when(repository.reserve(eq(ACTOR), eq(COMPANY), eq(ORDER), anyString(),
            anyString(), eq("TEST"), anyString()))
            .thenReturn(new BillingPaymentRepository.Reservation(existing, false));

        BillingPaymentService service = new BillingPaymentService(
            authorization, repository, providers, "TEST");

        assertThat(service.initiate(ACTOR, COMPANY, ORDER, "payment-key-123456"))
            .isEqualTo(existing);
        verify(gateway, never()).initiate(any());
        verify(repository, never()).finishCheckout(any(), anyString(), anyString());
    }

    @Test
    void disabledSimulatorAndUnauthorizedCompanyFailBeforeReservation() {
        AuthorizationService authorization = mock(AuthorizationService.class);
        BillingPaymentRepository repository = mock(BillingPaymentRepository.class);
        ObjectProvider<PaymentGateway> providers = mock(ObjectProvider.class);
        BillingPaymentService service = new BillingPaymentService(
            authorization, repository, providers, "TEST");

        assertThatThrownBy(() -> service.initiate(
            ACTOR, COMPANY, ORDER, "payment-key-123456"))
            .isInstanceOf(BillingService.BillingUnavailable.class);
        verify(repository, never()).reserve(
            any(), any(), any(), anyString(), anyString(), anyString(), anyString());

        PaymentGateway gateway = mock(PaymentGateway.class);
        when(providers.getIfAvailable()).thenReturn(gateway);
        when(gateway.providerCode()).thenReturn("INTERNAL_SIMULATOR");
        when(gateway.environment()).thenReturn("TEST");
        doThrow(new AuthorizationService.AuthorizationDenied())
            .when(authorization).requireCompany(eq(ACTOR), eq(COMPANY), any());
        assertThatThrownBy(() -> service.initiate(
            ACTOR, COMPANY, ORDER, "payment-key-123456"))
            .isInstanceOf(AuthorizationService.AuthorizationDenied.class);
        verify(repository, never()).reserve(
            any(), any(), any(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void uncertainProviderInitiationIsPersistedAndCannotBeRetried() {
        AuthorizationService authorization = mock(AuthorizationService.class);
        BillingPaymentRepository repository = mock(BillingPaymentRepository.class);
        ObjectProvider<PaymentGateway> providers = mock(ObjectProvider.class);
        PaymentGateway gateway = mock(PaymentGateway.class);
        BillingPaymentAttempt reserved = attempt(PaymentAttemptState.CHECKOUT_PENDING, 1);
        BillingPaymentAttempt unknown = attempt(PaymentAttemptState.UNKNOWN, 2);
        when(providers.getIfAvailable()).thenReturn(gateway);
        when(gateway.providerCode()).thenReturn("INTERNAL_SIMULATOR");
        when(gateway.environment()).thenReturn("TEST");
        when(repository.reserve(eq(ACTOR), eq(COMPANY), eq(ORDER), anyString(),
            anyString(), eq("TEST"), anyString()))
            .thenReturn(new BillingPaymentRepository.Reservation(reserved, true))
            .thenReturn(new BillingPaymentRepository.Reservation(unknown, false));
        when(gateway.initiate(any()))
            .thenThrow(new PaymentGateway.OutcomeUnknown(new java.util.concurrent.TimeoutException()));
        when(repository.getAttempt(ACTOR, COMPANY, ORDER, ATTEMPT))
            .thenReturn(Optional.of(unknown));
        BillingPaymentService service = new BillingPaymentService(
            authorization, repository, providers, "TEST");

        assertThat(service.initiate(ACTOR, COMPANY, ORDER, "payment-key-123456"))
            .isEqualTo(unknown);
        assertThat(service.initiate(ACTOR, COMPANY, ORDER, "payment-key-123456"))
            .isEqualTo(unknown);

        verify(repository).finishCheckout(reserved, "UNKNOWN", "UNCERTAIN");
        verify(gateway).initiate(any());
    }

    @Test
    void unknownProviderCannotFallBackToSimulator() {
        AuthorizationService authorization = mock(AuthorizationService.class);
        BillingPaymentRepository repository = mock(BillingPaymentRepository.class);
        ObjectProvider<PaymentGateway> providers = mock(ObjectProvider.class);
        PaymentGateway gateway = mock(PaymentGateway.class);
        when(providers.getIfAvailable()).thenReturn(gateway);
        when(gateway.providerCode()).thenReturn("UNRECOGNIZED_PROVIDER");
        when(gateway.environment()).thenReturn("TEST");
        BillingPaymentService service = new BillingPaymentService(
            authorization, repository, providers, "TEST");

        assertThatThrownBy(() -> service.initiate(
            ACTOR, COMPANY, ORDER, "payment-key-123456"))
            .isInstanceOf(BillingService.BillingUnavailable.class);
        verify(repository, never()).reserve(
            any(), any(), any(), anyString(), anyString(), anyString(), anyString());
    }

    private static BillingPaymentAttempt attempt(PaymentAttemptState state, long version) {
        return new BillingPaymentAttempt(ATTEMPT, ORDER, 1, "INTERNAL_SIMULATOR", "TEST",
            "sim-12345678-1234-1234-1234-123456789abc", new BigDecimal("123.45"),
            "LKR", state, version, Instant.parse("2026-12-01T12:00:00Z"),
            Instant.parse("2026-12-01T12:15:00Z"));
    }
}
