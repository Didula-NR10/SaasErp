package com.saaserp.erp.platform.tenancy.domain;

/** Foundation readiness never implies product entitlement or ERP admission. */
public enum TenantFoundationState {
    RESERVED, INITIALIZING, BASE_READY, RETRY_WAIT, QUARANTINED, MAINTENANCE
}
