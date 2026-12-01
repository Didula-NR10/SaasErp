package com.saaserp.erp.platform.administration;

import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/platform/customer-registrations")
public class PlatformCustomerAdminController {
    private final JdbcTemplate jdbc;
    public PlatformCustomerAdminController(JdbcTemplate jdbc){this.jdbc=jdbc;}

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
        if(request.idempotencyDigest()==null||!request.idempotencyDigest().matches("[0-9a-f]{64}")
            ||request.reasonCode()==null||!request.reasonCode().matches("[A-Z][A-Z0-9_]{1,47}"))
            throw new IllegalArgumentException("Invalid decision");
        boolean approved=Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.decide_customer_registration(?,?,?,?,?,?,?,?,?,?)
            """,Boolean.class,session.sessionId(),session.accountId(),session.sessionBindingDigest(),
            session.hostname(),accountId,request.expectedVersion(),action,request.reasonCode(),
            request.idempotencyDigest(),java.util.UUID.randomUUID()));
        if(!approved) throw new IllegalStateException("Customer decision denied");
    }
    private static PlatformSessionContext session(Authentication authentication) {
        if(authentication==null||!(authentication.getPrincipal() instanceof PlatformSessionContext session))
            throw new IllegalStateException("Platform session required");
        return session;
    }
    public record DecisionRequest(long expectedVersion,@NotBlank String reasonCode,
        @NotBlank String idempotencyDigest){}
}
