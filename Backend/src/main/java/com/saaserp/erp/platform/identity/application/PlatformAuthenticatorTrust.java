package com.saaserp.erp.platform.identity.application;

import com.saaserp.erp.platform.identity.domain.PlatformAuthenticatorAssurance;

public interface PlatformAuthenticatorTrust {
    PlatformAuthenticatorAssurance verify(String aaguid, boolean backupEligible, boolean backupState);
}
