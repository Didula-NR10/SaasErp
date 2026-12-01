package com.saaserp.erp.platform.notifications;

import com.saaserp.erp.platform.authorization.application.PlatformAuthorizationService;
import com.saaserp.erp.platform.authorization.domain.Permission;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/platform/notifications")
public class NotificationController {
    private final NotificationDeliveryService notifications;
    private final PlatformAuthorizationService authorization;

    public NotificationController(NotificationDeliveryService notifications,PlatformAuthorizationService authorization) {
        this.notifications=notifications;this.authorization=authorization;
    }

    @GetMapping("/status")
    public java.util.Map<String,Long> status(Authentication authentication) {
        authorization.require(platformSession(authentication),new Permission("platform.notification.read"));
        return notifications.status();
    }
    @PostMapping("/process")
    public java.util.Map<String,Object> process(Authentication authentication) {
        PlatformSessionContext session=platformSession(authentication);
        authorization.require(session,new Permission("platform.notification.manage"));
        return java.util.Map.of("processed",notifications.processNext());
    }
    private static PlatformSessionContext platformSession(Authentication authentication) {
        if(authentication==null||!(authentication.getPrincipal() instanceof PlatformSessionContext session)) throw new IllegalStateException("Platform session required");
        return session;
    }
}
