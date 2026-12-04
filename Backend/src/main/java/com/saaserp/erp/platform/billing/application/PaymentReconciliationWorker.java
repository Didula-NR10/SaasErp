package com.saaserp.erp.platform.billing.application;

import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="app.billing.payhere.retrieval.enabled",havingValue="true")
public class PaymentReconciliationWorker {
    private final PaymentReconciliationRepository repository;
    private final PaymentRetrieval provider;
    public PaymentReconciliationWorker(PaymentReconciliationRepository repository, PaymentRetrieval provider) {
        this.repository=repository; this.provider=provider;
    }
    @Scheduled(initialDelayString="${app.billing.payhere.retrieval.poll-interval:PT10S}",
        fixedDelayString="${app.billing.payhere.retrieval.poll-interval:PT10S}")
    public void scheduledProcess() { processPending(); }

    public int processPending() {
        if(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Reconciliation cannot run inside a database transaction");
        UUID worker=UUID.randomUUID(); int completed=0;
        // Claim one immediately before each request; never hold DB locks during HTTP.
        for (int i=0;i<5;i++) {
            var claim=repository.claim(worker,provider.merchantId());
            if(claim.isEmpty()) break;
            PaymentRetrieval.Result result;
            try { result=provider.retrieve(claim.get().orderReference()); }
            catch(RuntimeException unavailable) {
                result=new PaymentRetrieval.Result(provider.merchantId(),"SANDBOX","UNAVAILABLE",java.util.List.of());
            }
            repository.complete(claim.get(),result); completed++;
        }
        return completed;
    }
}
