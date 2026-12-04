package com.saaserp.erp.platform.billing.api;

import com.saaserp.erp.platform.billing.application.SubscriptionService;
import com.saaserp.erp.platform.billing.application.SubscriptionRepository;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/billing/orders/{order}/subscription")
public class SubscriptionController {
    private final SubscriptionService subscriptions;
    public SubscriptionController(SubscriptionService subscriptions){this.subscriptions=subscriptions;}
    @PostMapping public SubscriptionRepository.Status allocate(@AuthenticationPrincipal SessionGrant actor,@PathVariable UUID order){
        return subscriptions.allocate(actor,order);
    }
    @GetMapping public SubscriptionRepository.Status status(@AuthenticationPrincipal SessionGrant actor,@PathVariable UUID order){
        return subscriptions.status(actor,order);
    }
}
