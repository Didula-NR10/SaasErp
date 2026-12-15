package com.saaserp.erp.platform.tenancy.domain;

/** MIGRATED and READY have no Stage 03 activation entrypoint. */
public enum TenantProductState {
    NOT_PROVISIONED, PROVISIONING, MIGRATED, READY, RETRY_WAIT, QUARANTINED
}
