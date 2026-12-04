package com.saaserp.erp.platform.billing;

import com.saaserp.erp.platform.billing.application.*;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BillingAdministrationServiceTest {
    final BillingAdministrationRepository repository=mock(BillingAdministrationRepository.class);
    final PaymentRefund provider=mock(PaymentRefund.class);
    final BillingAdministrationService service=new BillingAdministrationService(repository,provider);
    final PlatformSessionContext actor=new PlatformSessionContext(UUID.randomUUID(),UUID.randomUUID(),"a".repeat(64),"admin.hich.com");
    final UUID refund=UUID.randomUUID(),attempt=UUID.randomUUID(),token=UUID.randomUUID();
    Map<String,Object> claim(){return Map.of("id",refund,"attemptId",attempt,"leaseToken",token,"merchantId","1000000","paymentReference","10001","amount","100.00","currency","LKR");}
    @Test void networkIsOutsideDatabaseTransactionAndExceptionsBecomeDurableUnknown() {
        when(provider.executionEnabled()).thenReturn(true);
        when(repository.command(eq(actor),eq("EXECUTE_REFUND"),eq(refund),eq(2L),isNull(),isNull(),anyString())).thenReturn(claim());
        when(provider.refund(any())).thenAnswer(invocation->{assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();throw new IllegalStateException("synthetic transport timeout");});
        when(repository.complete(eq(attempt),eq(token),any())).thenReturn("UNKNOWN");
        assertThat(service.command(actor,"EXECUTE_REFUND",refund,2,null,null,"synthetic-refund-key").get("state")).isEqualTo("UNKNOWN");
        verify(repository).complete(attempt,token,new PaymentRefund.Result("UNKNOWN",null));
    }
    @Test void concurrentReplayNeverResendsAndReturnsOnlyPublicFields() {
        when(provider.executionEnabled()).thenReturn(true);var replay=new HashMap<>(claim());replay.put("replay",true);
        when(repository.command(any(),anyString(),any(),anyLong(),isNull(),isNull(),anyString())).thenReturn(replay);
        assertThat(service.command(actor,"EXECUTE_REFUND",refund,2,null,null,"synthetic-refund-key")).doesNotContainKeys("leaseToken","merchantId","paymentReference");
        verify(provider,never()).refund(any());verify(repository,never()).complete(any(),any(),any());
    }
    @Test void outerDatabaseTransactionsAreRejectedBeforeClaimOrNetwork() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {assertThatThrownBy(()->service.command(actor,"EXECUTE_REFUND",refund,2,null,null,"synthetic-refund-key")).isInstanceOf(IllegalStateException.class);}
        finally {TransactionSynchronizationManager.setActualTransactionActive(false);}
        verifyNoInteractions(repository,provider);
    }
}
