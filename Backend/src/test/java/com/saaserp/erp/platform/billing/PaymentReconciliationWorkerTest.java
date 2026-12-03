package com.saaserp.erp.platform.billing;

import com.saaserp.erp.platform.billing.application.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class PaymentReconciliationWorkerTest {
    private final PaymentReconciliationRepository repository=mock(PaymentReconciliationRepository.class);
    private final PaymentRetrieval provider=mock(PaymentRetrieval.class);
    private final PaymentReconciliationRepository.Claim claim=new PaymentReconciliationRepository.Claim(
        UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),1,"ph-"+UUID.randomUUID());
    private PaymentReconciliationWorker worker(){when(provider.merchantId()).thenReturn("1000000");return new PaymentReconciliationWorker(repository,provider);}
    @Test void workerUsesStoredOrderAndCompletesOutsideNetworkCallBeforeClaimingMore() {
        var worker=worker();var result=new PaymentRetrieval.Result("1000000","SANDBOX","NOT_FOUND",List.of());
        when(repository.claim(any(),eq("1000000"))).thenReturn(Optional.of(claim),Optional.empty());
        when(provider.retrieve(claim.orderReference())).thenReturn(result);
        assertThat(worker.processPending()).isOne();
        var order=inOrder(repository,provider);
        order.verify(repository).claim(any(),eq("1000000"));order.verify(provider).retrieve(claim.orderReference());
        order.verify(repository).complete(claim,result);order.verify(repository).claim(any(),eq("1000000"));
    }
    @Test void workerHasFiveClaimBoundAndPreservesUnavailability() {
        var worker=worker();when(repository.claim(any(),eq("1000000"))).thenReturn(Optional.of(claim));
        when(provider.retrieve(anyString())).thenThrow(new IllegalStateException("Synthetic network error"));
        assertThat(worker.processPending()).isEqualTo(5);
        verify(repository,times(5)).complete(eq(claim),argThat(result->result.outcome().equals("UNAVAILABLE")&&result.transactions().isEmpty()));
    }
    @Test void enclosingTransactionIsRejectedBeforeClaimsOrNetworkRequests() {
        var worker=worker();
        org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(worker::processPending).isInstanceOf(IllegalStateException.class);
            verifyNoInteractions(repository);verify(provider,never()).retrieve(anyString());
        } finally {org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(false);}
    }
    @Test void databaseCompletionFailureLeavesRecoveryToDurableLease() {
        var worker=worker();when(repository.claim(any(),eq("1000000"))).thenReturn(Optional.of(claim));
        when(provider.retrieve(anyString())).thenReturn(new PaymentRetrieval.Result("1000000","SANDBOX","NOT_FOUND",List.of()));
        when(repository.complete(any(),any())).thenThrow(new IllegalStateException("Synthetic rollback"));
        assertThatThrownBy(worker::processPending).isInstanceOf(IllegalStateException.class);
        verify(repository).claim(any(),eq("1000000"));verify(provider).retrieve(claim.orderReference());
    }
}
