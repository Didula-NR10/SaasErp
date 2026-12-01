package com.saaserp.erp.platform.identity;

import com.saaserp.erp.platform.identity.application.PlatformAuthenticatorTrust;
import com.saaserp.erp.platform.identity.application.ProtectionFailure;
import com.saaserp.erp.platform.identity.infrastructure.PlatformAdminRegistrationAssuranceVerifier;
import com.webauthn4j.data.attestation.AttestationObject;
import com.webauthn4j.data.attestation.authenticator.AAGUID;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.authenticator.AuthenticatorData;
import com.webauthn4j.data.extension.authenticator.RegistrationExtensionAuthenticatorOutput;
import com.webauthn4j.verifier.RegistrationObject;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlatformAdminRegistrationAssuranceVerifierTest {
    private static final AAGUID AAGUID_VALUE = new AAGUID("b7d4f7f5-8a64-4a43-92e6-0d8c9762b6f1");

    @Test
    void delegatesAuthenticatedDeviceFlagsAndAaguidToTheTrustPolicy() {
        var trust = mock(PlatformAuthenticatorTrust.class);
        var verifier = new PlatformAdminRegistrationAssuranceVerifier(trust);
        var registration = registration("packed", true, false, false);

        verifier.verify(registration);

        verify(trust).verify(AAGUID_VALUE.toString(), false, false);
    }

    @Test
    void rejectsNoneAttestationAndMissingUvBeforeTrustPolicy() {
        var trust = mock(PlatformAuthenticatorTrust.class);
        var verifier = new PlatformAdminRegistrationAssuranceVerifier(trust);

        assertThatThrownBy(() -> verifier.verify(registration("none", true, false, false)))
            .isExactlyInstanceOf(ProtectionFailure.class);
        assertThatThrownBy(() -> verifier.verify(registration("packed", false, false, false)))
            .isExactlyInstanceOf(ProtectionFailure.class);
        verifyNoInteractions(trust);
    }

    @Test
    void sendsBackupFlagsToTheFailClosedTrustPolicy() {
        var trust = mock(PlatformAuthenticatorTrust.class);
        var verifier = new PlatformAdminRegistrationAssuranceVerifier(trust);

        verifier.verify(registration("packed", true, true, false));

        verify(trust).verify(AAGUID_VALUE.toString(), true, false);
    }

    @SuppressWarnings("unchecked")
    private static RegistrationObject registration(String format, boolean uv, boolean backupEligible, boolean backupState) {
        var registration = mock(RegistrationObject.class);
        var attestation = mock(AttestationObject.class);
        var authenticatorData = mock(AuthenticatorData.class);
        var credentialData = mock(AttestedCredentialData.class);
        when(registration.getAttestationObject()).thenReturn(attestation);
        when(attestation.getFormat()).thenReturn(format);
        when(attestation.getAuthenticatorData()).thenReturn(authenticatorData);
        when(authenticatorData.isFlagUV()).thenReturn(uv);
        when(authenticatorData.isFlagBE()).thenReturn(backupEligible);
        when(authenticatorData.isFlagBS()).thenReturn(backupState);
        when(authenticatorData.getAttestedCredentialData()).thenReturn(credentialData);
        when(credentialData.getAaguid()).thenReturn(AAGUID_VALUE);
        return registration;
    }
}
