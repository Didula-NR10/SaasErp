package com.saaserp.erp.platform.identity.infrastructure;

import com.saaserp.erp.platform.identity.application.PlatformAuthenticatorTrust;
import com.saaserp.erp.platform.identity.application.ProtectionFailure;
import com.webauthn4j.verifier.CustomRegistrationVerifier;
import com.webauthn4j.verifier.RegistrationObject;

public final class PlatformAdminRegistrationAssuranceVerifier implements CustomRegistrationVerifier {
    private final PlatformAuthenticatorTrust trust;

    public PlatformAdminRegistrationAssuranceVerifier(PlatformAuthenticatorTrust trust) {
        this.trust = trust;
    }

    @Override
    public void verify(RegistrationObject registration) {
        if (registration == null || registration.getAttestationObject() == null
                || "none".equals(registration.getAttestationObject().getFormat())) {
            throw new ProtectionFailure();
        }
        var authenticatorData = registration.getAttestationObject().getAuthenticatorData();
        if (authenticatorData == null || !authenticatorData.isFlagUV()
                || authenticatorData.getAttestedCredentialData() == null
                || authenticatorData.getAttestedCredentialData().getAaguid() == null) {
            throw new ProtectionFailure();
        }
        trust.verify(authenticatorData.getAttestedCredentialData().getAaguid().toString(),
            authenticatorData.isFlagBE(), authenticatorData.isFlagBS());
    }
}
