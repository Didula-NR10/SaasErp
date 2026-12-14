package com.saaserp.erp.platform.tenancy.api;

import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.tenancy.application.TenantResourceQueries;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name="app.tenant-runtime.enabled",havingValue="true")
@RequestMapping("/api/v1/erp/{product}")
public final class TenantResourceController {
    private final TenantResourceQueries queries;
    public TenantResourceController(TenantResourceQueries queries){this.queries=queries;}
    @GetMapping("/readiness") public TenantResourceQueries.Status readiness(@AuthenticationPrincipal SessionGrant principal,@PathVariable String product){return queries.readiness(principal,product);}
}
