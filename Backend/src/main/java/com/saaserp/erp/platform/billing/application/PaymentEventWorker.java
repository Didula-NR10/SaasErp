package com.saaserp.erp.platform.billing.application;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
    name = "app.billing.simulator.enabled", havingValue = "true")
public class PaymentEventWorker {
    private static final int CLAIM_LIMIT = 25;
    private final PaymentEventRepository repository;
    private final PaymentGateway gateway;

    public PaymentEventWorker(PaymentEventRepository repository, PaymentGateway gateway) {
        this.repository = Objects.requireNonNull(repository);
        this.gateway = Objects.requireNonNull(gateway);
    }

    @Scheduled(
        initialDelayString = "${app.billing.event-poll-interval:PT10S}",
        fixedDelayString = "${app.billing.event-poll-interval:PT10S}")
    public void scheduledProcess() {
        processPending();
    }

    public List<PaymentEventRepository.Completion> processPending() {
        UUID workerId = UUID.randomUUID();
        List<PaymentEventRepository.Completion> completions = new ArrayList<>();
        for (PaymentEventRepository.ClaimedEvent event : repository.claim(workerId, CLAIM_LIMIT)) {
            PaymentGateway.RetrievalResult retrieval = gateway.retrieve(
                event.providerOrderReference());
            completions.add(repository.complete(event.receiptId(), workerId, retrieval));
        }
        return List.copyOf(completions);
    }
}
