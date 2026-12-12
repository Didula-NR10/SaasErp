package com.saaserp.erp.platform.tenancy.application;

import java.util.UUID;
import com.saaserp.erp.platform.tenancy.domain.TenantFoundationState;
import com.saaserp.erp.platform.tenancy.domain.TenantProductState;
import com.saaserp.erp.shared.tenant.domain.TenantId;

/** Non-HTTP issuer contract. Every invocation rechecks the current verified billing claim. */
public interface TenantInitializationRepository {
    record Reservation(TenantId tenant, UUID foundationJob, long generation,
                       TenantFoundationState foundation, TenantProductState resource, String manifestDigest) { }
    Reservation reserve(UUID event, UUID claim, UUID correlation);
    TenantFoundationState initialize(UUID event, UUID claim, UUID correlation);
}
