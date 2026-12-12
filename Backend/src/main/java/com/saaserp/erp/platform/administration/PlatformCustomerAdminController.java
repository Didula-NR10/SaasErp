package com.saaserp.erp.platform.administration;

import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.UUID;
import com.saaserp.erp.platform.administration.application.CustomerDecisionService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/platform/customer-registrations")
public class PlatformCustomerAdminController {
    private final CustomerDecisionService decisions;
    public PlatformCustomerAdminController(CustomerDecisionService decisions){this.decisions=decisions;}

    @PostMapping("/{accountId}/approve")
    public void approve(Authentication authentication,@PathVariable UUID accountId,@Valid @RequestBody DecisionRequest request) {
        decide(authentication,accountId,request,"APPROVE");
    }
    @PostMapping("/{accountId}/reject")
    public void reject(Authentication authentication,@PathVariable UUID accountId,@Valid @RequestBody DecisionRequest request) {
        decide(authentication,accountId,request,"REJECT");
    }
    private void decide(Authentication authentication,UUID accountId,DecisionRequest request,String action) {
        PlatformSessionContext session=session(authentication);
        decisions.decide(session, accountId, request.expectedVersion(), action, request.reasonCode(), request.idempotencyDigest());
    }

    private static PlatformSessionContext session(Authentication authentication) {
        if(authentication==null||!(authentication.getPrincipal() instanceof PlatformSessionContext session))
            throw new IllegalStateException("Platform session required");
        return session;
    }
    public record DecisionRequest(long expectedVersion,@NotBlank String reasonCode,
        @NotBlank String idempotencyDigest){}
}
