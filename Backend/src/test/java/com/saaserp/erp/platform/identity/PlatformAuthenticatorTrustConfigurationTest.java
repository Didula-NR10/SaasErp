package com.saaserp.erp.platform.identity;

import com.saaserp.erp.platform.identity.application.PlatformAuthenticatorMetadataState;
import com.saaserp.erp.platform.identity.application.ProtectionFailure;
import com.saaserp.erp.platform.identity.infrastructure.PlatformAuthenticatorTrustConfiguration;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

class PlatformAuthenticatorTrustConfigurationTest {
    @Test
    void missingOperatorTrustRootLeavesPlatformAuthenticatorRegistrationUnavailable() {
        var configuration = PlatformAuthenticatorTrustConfiguration.create("", mock(PlatformAuthenticatorMetadataState.class),
            Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC));

        assertThatThrownBy(() -> configuration.policy().verify("b7d4f7f5-8a64-4a43-92e6-0d8c9762b6f1", false, false))
            .isExactlyInstanceOf(ProtectionFailure.class);
        assertThat(configuration.trustAnchors().find(
            new com.webauthn4j.data.attestation.authenticator.AAGUID("b7d4f7f5-8a64-4a43-92e6-0d8c9762b6f1")))
            .isEmpty();
    }
}
