package com.saaserp.erp.shared.tenant.application.credential;

import java.time.Instant;
import java.util.Objects;
import com.saaserp.erp.shared.tenant.domain.TenantId;

/** Non-secret immutable authority; login spelling is the Stage 02C contract. */
public record CredentialBinding(TenantId tenant, String database, Purpose purpose,
                                long generation, Instant expiresAt) {
    public enum Purpose { RUNTIME, MIGRATION }
    public CredentialBinding {
        Objects.requireNonNull(tenant); Objects.requireNonNull(purpose); Objects.requireNonNull(expiresAt);
        if (!("hich_erp".equals(database) || "hich_erp_test".equals(database)) || generation <= 0) {
            throw new IllegalArgumentException("Invalid tenant credential binding");
        }
    }
    public String login() {
        return "hich_" + (database.equals("hich_erp") ? "d" : "t") + "_"
                + (purpose == Purpose.RUNTIME ? "r" : "m") + "_"
                + tenant.value().toString().replace("-", "") + "_g" + generation;
    }
}
