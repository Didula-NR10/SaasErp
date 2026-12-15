package com.saaserp.erp.shared.tenant.application.credential;

import java.util.Optional;
import com.saaserp.erp.shared.tenant.domain.TenantId;

/** Runtime-only encrypted reads; no role control, migration envelope or key material access. */
public interface RuntimeCredentialRepository {
    Optional<EncryptedCredential> active(TenantId tenant);
    boolean usable(EncryptedCredential expected, boolean requireActive);
}
