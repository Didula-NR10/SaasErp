package com.saaserp.erp.platform.billing.infrastructure;

import java.math.BigDecimal;
import java.time.Instant;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

public final class PaymentEventTestSigner {
    private PaymentEventTestSigner() { }

    public static SimulatorPaymentGateway.SignedPaymentEvent sign(
            HmacPaymentEventAuthenticator authenticator,
            ObjectMapper objectMapper,
            String eventId,
            Instant issuedAt,
            String orderReference,
            String transactionReference,
            BigDecimal amount,
            String currency,
            String state) {
        var payload = new HmacPaymentEventAuthenticator.SimulatorEventPayload(
            eventId, issuedAt, orderReference, transactionReference, amount, currency, state);
        try {
            byte[] body = objectMapper.writeValueAsBytes(payload);
            return new SimulatorPaymentGateway.SignedPaymentEvent(
                body, authenticator.keyId(), issuedAt,
                authenticator.signForSimulator(body, issuedAt));
        } catch (JacksonException invalid) {
            throw new IllegalStateException("Unable to serialize test payment event", invalid);
        }
    }
}
