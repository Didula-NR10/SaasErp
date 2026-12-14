package com.saaserp.erp.platform.tenancy.application;

import java.util.UUID;
import com.saaserp.erp.platform.identity.domain.SessionGrant;

/** Authenticated principal comes from the server security context; no client tenant/schema authority. */
public interface TenantResourceQueries {
    record Status(UUID companyId,String product,boolean ready) { }
    Status readiness(SessionGrant principal,String product);
}
