package com.saaserp.erp.platform;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.saaserp.erp.platform.authorization.application.PlatformAuthorizationService;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.notifications.NotificationDeliveryService;
import com.saaserp.erp.platform.support.SupportService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class Stage06OperationTest {
    private final JdbcTemplate jdbc=mock(JdbcTemplate.class);
    private final PlatformAuthorizationService authorization=mock(PlatformAuthorizationService.class);
    private final SupportService support=new SupportService(jdbc,authorization);

    @Test
    void supportRejectsUnsafeTextAndUnknownCategory() {
        SessionGrant actor=new SessionGrant(UUID.randomUUID(),UUID.randomUUID(),null,"admin.hich.com",
            1,1,1,Instant.now(),false,"PASSWORD");
        assertThatThrownBy(()->support.create(actor,"x","<SCRIPT","body","NORMAL"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->support.create(actor,"valid subject","UNKNOWN","valid body","NORMAL"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void notificationEnqueueRejectsInvalidEventIdentity() {
        NotificationDeliveryService notifications=new NotificationDeliveryService(jdbc);
        assertThatThrownBy(()->notifications.enqueue(null,"ACCOUNT_APPROVAL",UUID.randomUUID(),null,
            "account.approved","{}"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void supportStatusRequiresExplicitStepUp() {
        PlatformSessionContext session=new PlatformSessionContext(UUID.randomUUID(),UUID.randomUUID(),
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef","admin.hich.com");
        assertThatThrownBy(()->support.updateStatus(session,UUID.randomUUID(),1,"IN_PROGRESS",null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Step-up");
    }
}
