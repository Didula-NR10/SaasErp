package com.saaserp.erp.platform.identity.infrastructure;

import com.saaserp.erp.platform.identity.application.PlatformAuthenticatorTrust;
import com.saaserp.erp.platform.identity.application.ProtectionFailure;
import com.saaserp.erp.platform.identity.domain.PlatformAuthenticatorAssurance;

public final class UnavailablePlatformAuthenticatorTrust implements PlatformAuthenticatorTrust {
    @Override
    public PlatformAuthenticatorAssurance verify(String aaguid, boolean backupEligible, boolean backupState) {
        throw new ProtectionFailure();
    }
}
