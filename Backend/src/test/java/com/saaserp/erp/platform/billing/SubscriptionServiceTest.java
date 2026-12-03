package com.saaserp.erp.platform.billing;

import com.saaserp.erp.platform.billing.application.*;
import com.saaserp.erp.platform.authorization.application.AuthorizationService;
import com.saaserp.erp.platform.authorization.domain.Permission;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SubscriptionServiceTest {
    private final SubscriptionRepository repository=mock(SubscriptionRepository.class);
    private final AuthorizationService authorization=mock(AuthorizationService.class);
    private final SubscriptionService service=new SubscriptionService(repository,authorization);
    private final SessionGrant actor=new SessionGrant(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"subscription.test",1,1,1,Instant.now(),false);
    private final Permission permission=new Permission("company.members.read");
    @Test void unknownOrUnauthorizedRequestsCannotQueryEntitlements() {
        assertThat(service.permits(null,permission,"mobile_shop","defined.feature",1)).isFalse();
        assertThat(service.permits(actor,permission,"mobile_shop","defined.feature",-1)).isFalse();
        assertThat(service.permits(actor,permission,"mobile_shop","defined.feature",1)).isFalse();
        verifyNoInteractions(repository);
    }
    @Test void positiveDecisionIsNeverCachedAndDatabaseFailureCannotGrantAccess() {
        when(authorization.permitsCompany(actor,actor.companyId(),permission)).thenReturn(true);
        when(repository.permits(actor,permission.value(),"mobile_shop","defined.feature",1)).thenReturn(true,false)
            .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("Synthetic database outage"));
        assertThat(service.permits(actor,permission,"mobile_shop","defined.feature",1)).isTrue();
        assertThat(service.permits(actor,permission,"mobile_shop","defined.feature",1)).isFalse();
        assertThatThrownBy(()->service.permits(actor,permission,"mobile_shop","defined.feature",1)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        verify(repository,times(3)).permits(actor,permission.value(),"mobile_shop","defined.feature",1);
    }
}
