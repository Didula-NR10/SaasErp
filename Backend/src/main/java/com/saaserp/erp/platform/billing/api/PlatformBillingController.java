package com.saaserp.erp.platform.billing.api;

import com.saaserp.erp.platform.billing.application.BillingAdministrationService;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/platform/billing")
public final class PlatformBillingController {
    private final BillingAdministrationService billing;
    public PlatformBillingController(BillingAdministrationService billing){this.billing=billing;}
    @GetMapping({"/orders","/subscriptions","/reconciliation/cases","/refunds","/audit"})
    public Map<String,Object> read(Authentication authentication,jakarta.servlet.http.HttpServletRequest request,
            @RequestParam(required=false) UUID companyId,@RequestParam(required=false) String state,
            @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size) {
        String path=request.getServletPath();
        String kind=path.endsWith("/orders")?"ORDERS":path.endsWith("/subscriptions")?"SUBSCRIPTIONS":path.endsWith("/cases")?"CASES":path.endsWith("/refunds")?"REFUNDS":"AUDIT";
        return billing.read(actor(authentication),kind,companyId,state,page,size);
    }
    public record Request(@NotNull UUID targetId,@Min(1) long expectedVersion,@Pattern(regexp="[A-Z_]{1,48}") String reasonCode,UUID stepUpId){}
    @PostMapping({"/reconciliation/cases","/refunds"})
    public Map<String,Object> create(Authentication auth,jakarta.servlet.http.HttpServletRequest http,
            @RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Request request) {
        return billing.command(actor(auth),http.getServletPath().endsWith("/refunds")?"REQUEST_REFUND":"OPEN_CASE",
            request.targetId(),request.expectedVersion(),request.reasonCode(),request.stepUpId(),key);
    }
    public record Transition(@Min(1) long expectedVersion,@Pattern(regexp="[A-Z_]{1,48}") String reasonCode,UUID stepUpId){}
    @PostMapping({"/reconciliation/cases/{id}/assign","/reconciliation/cases/{id}/reconcile","/reconciliation/cases/{id}/resolve","/refunds/{id}/approve","/refunds/{id}/execute"})
    public Map<String,Object> transition(Authentication auth,jakarta.servlet.http.HttpServletRequest http,@PathVariable UUID id,
            @RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Transition request) {
        String path=http.getServletPath();
        String operation=path.endsWith("/assign")?"ASSIGN_CASE":path.endsWith("/reconcile")?"RECONCILE":path.endsWith("/resolve")?"RESOLVE_CASE":path.endsWith("/approve")?"APPROVE_REFUND":"EXECUTE_REFUND";
        return billing.command(actor(auth),operation,id,request.expectedVersion(),request.reasonCode(),request.stepUpId(),key);
    }
    private static PlatformSessionContext actor(Authentication auth) {
        if(auth==null||!(auth.getPrincipal() instanceof PlatformSessionContext actor))
            throw new com.saaserp.erp.platform.authorization.application.PlatformAuthorizationService.PlatformAuthorizationDenied();
        return actor;
    }
}
