package com.saaserp.erp.platform.billing.application;

import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
    name = "app.billing.simulator.enabled", havingValue = "true")
public class PaymentEventService {
    private final PaymentEventAuthenticator authenticator;
    private final PaymentEventRepository repository;
    private final String environment;

    public PaymentEventService(PaymentEventAuthenticator authenticator,
            PaymentEventRepository repository,
            @Value("${app.billing.simulator.environment:TEST}") String environment) {
        this.authenticator = Objects.requireNonNull(authenticator);
        this.repository = Objects.requireNonNull(repository);
        this.environment = Objects.requireNonNull(environment);
    }

    public PaymentEventRepository.Receipt accept(
            byte[] rawPayload, String keyId, java.time.Instant issuedAt, String signature) {
        VerifiedPaymentEvent event = authenticator.verify(rawPayload, keyId, issuedAt, signature);
        return repository.receive(environment, event);
    }

}
