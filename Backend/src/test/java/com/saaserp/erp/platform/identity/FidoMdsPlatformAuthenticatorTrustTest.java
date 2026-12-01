package com.saaserp.erp.platform.identity;

import com.saaserp.erp.platform.identity.application.PlatformAuthenticatorMetadataState;
import com.saaserp.erp.platform.identity.application.ProtectionFailure;
import com.saaserp.erp.platform.identity.domain.PlatformAuthenticatorAssurance;
import com.saaserp.erp.platform.identity.infrastructure.FidoMdsPlatformAuthenticatorTrust;
import com.webauthn4j.anchor.TrustAnchorRepository;
import com.webauthn4j.data.AttachmentHint;
import com.webauthn4j.data.KeyProtectionType;
import com.webauthn4j.data.attestation.authenticator.AAGUID;
import com.webauthn4j.metadata.MetadataBLOBProvider;
import com.webauthn4j.metadata.data.MetadataBLOB;
import com.webauthn4j.metadata.data.MetadataBLOBPayload;
import com.webauthn4j.metadata.data.MetadataBLOBPayloadEntry;
import com.webauthn4j.metadata.data.statement.MetadataStatement;
import com.webauthn4j.metadata.data.toc.AuthenticatorStatus;
import com.webauthn4j.metadata.data.toc.StatusReport;
import java.security.cert.TrustAnchor;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class FidoMdsPlatformAuthenticatorTrustTest {
    private static final String ROOT_DIGEST = "a".repeat(64);
    private final AAGUID aaguid = new AAGUID("b7d4f7f5-8a64-4a43-92e6-0d8c9762b6f1");
    private final MetadataBLOBProvider provider = mock(MetadataBLOBProvider.class);
    private final TrustAnchorRepository trustAnchors = mock(TrustAnchorRepository.class);
    private final PlatformAuthenticatorMetadataState metadataState = mock(PlatformAuthenticatorMetadataState.class);
    private final MetadataBLOB blob = mock(MetadataBLOB.class);
    private final MetadataBLOBPayload payload = mock(MetadataBLOBPayload.class);
    private final MetadataBLOBPayloadEntry entry = mock(MetadataBLOBPayloadEntry.class);
    private final MetadataStatement statement = mock(MetadataStatement.class);
    private final StatusReport statusReport = mock(StatusReport.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC);
    private FidoMdsPlatformAuthenticatorTrust trust;

    @BeforeEach
    void setUp() {
        when(provider.provide()).thenReturn(blob);
        when(blob.isValidSignature()).thenReturn(true);
        when(blob.getSignature()).thenReturn(new byte[] {1, 2, 3});
        when(blob.getPayload()).thenReturn(payload);
        when(payload.getNo()).thenReturn(7);
        when(payload.getNextUpdate()).thenReturn(LocalDate.of(2026, 12, 1));
        when(payload.getEntries()).thenReturn(List.of(entry));
        when(entry.getAaguid()).thenReturn(aaguid);
        when(entry.getMetadataStatement()).thenReturn(statement);
        when(entry.getStatusReports()).thenReturn(List.of(statusReport));
        when(statement.getAaguid()).thenReturn(aaguid);
        when(statusReport.getStatus()).thenReturn(AuthenticatorStatus.FIDO_CERTIFIED);
        when(statement.getAttestationRootCertificates()).thenReturn(List.of(mock(X509Certificate.class)));
        when(statement.getKeyProtection()).thenReturn(List.of(KeyProtectionType.HARDWARE));
        when(statement.getAttachmentHint()).thenReturn(List.of(AttachmentHint.INTERNAL));
        when(trustAnchors.find(aaguid)).thenReturn(Set.of(new TrustAnchor(mock(X509Certificate.class), null)));
        when(metadataState.accept(eq(7), eq(LocalDate.of(2026, 12, 1)), anyString(), eq(ROOT_DIGEST)))
            .thenReturn(true);
        trust = new FidoMdsPlatformAuthenticatorTrust(provider, trustAnchors, metadataState, ROOT_DIGEST, clock);
    }

    @Test
    void acceptsFreshFidoCertifiedHardwareBoundPlatformAuthenticator() {
        assertThat(trust.verify(aaguid.toString(), false, false))
            .isEqualTo(PlatformAuthenticatorAssurance.PLATFORM_DEVICE_BOUND);
        verify(metadataState).accept(eq(7), eq(LocalDate.of(2026, 12, 1)), anyString(), eq(ROOT_DIGEST));
    }

    @Test
    void classifiesSignedExternalAttachmentHintSeparately() {
        when(statement.getAttachmentHint()).thenReturn(List.of(AttachmentHint.EXTERNAL));

        assertThat(trust.verify(aaguid.toString(), false, false))
            .isEqualTo(PlatformAuthenticatorAssurance.EXTERNAL_FIDO2_DEVICE_BOUND);
    }

    @Test
    void rejectsSyncedBackupFlagsBeforeConsultingMetadata() {
        assertThatThrownBy(() -> trust.verify(aaguid.toString(), true, false))
            .isExactlyInstanceOf(ProtectionFailure.class);
        assertThatThrownBy(() -> trust.verify(aaguid.toString(), false, true))
            .isExactlyInstanceOf(ProtectionFailure.class);
        verifyNoInteractions(provider, metadataState);
    }

    @Test
    void rejectsStaleMetadataAndMetadataRollback() {
        when(payload.getNextUpdate()).thenReturn(LocalDate.of(2026, 11, 30));
        assertThatThrownBy(() -> trust.verify(aaguid.toString(), false, false))
            .isExactlyInstanceOf(ProtectionFailure.class);
        verifyNoInteractions(metadataState);

        when(payload.getNextUpdate()).thenReturn(LocalDate.of(2026, 12, 1));
        when(metadataState.accept(anyInt(), any(), anyString(), anyString())).thenReturn(false);
        assertThatThrownBy(() -> trust.verify(aaguid.toString(), false, false))
            .isExactlyInstanceOf(ProtectionFailure.class);
    }

    @Test
    void rejectsCompromisedUncertifiedOrAmbiguousAuthenticators() {
        when(statusReport.getStatus()).thenReturn(AuthenticatorStatus.REVOKED);
        assertThatThrownBy(() -> trust.verify(aaguid.toString(), false, false))
            .isExactlyInstanceOf(ProtectionFailure.class);

        when(statusReport.getStatus()).thenReturn(AuthenticatorStatus.FIDO_CERTIFIED);
        when(statement.getKeyProtection()).thenReturn(List.of(KeyProtectionType.HARDWARE, KeyProtectionType.SOFTWARE));
        assertThatThrownBy(() -> trust.verify(aaguid.toString(), false, false))
            .isExactlyInstanceOf(ProtectionFailure.class);

        when(statement.getKeyProtection()).thenReturn(List.of(KeyProtectionType.HARDWARE));
        when(statement.getAttachmentHint()).thenReturn(List.of(AttachmentHint.INTERNAL, AttachmentHint.EXTERNAL));
        assertThatThrownBy(() -> trust.verify(aaguid.toString(), false, false))
            .isExactlyInstanceOf(ProtectionFailure.class);
    }

    @Test
    void rejectsZeroAaguidMissingTrustRootsAndEmptyStatuses() {
        assertThatThrownBy(() -> trust.verify(AAGUID.ZERO.toString(), false, false))
            .isExactlyInstanceOf(ProtectionFailure.class);

        when(trustAnchors.find(aaguid)).thenReturn(Set.of());
        assertThatThrownBy(() -> trust.verify(aaguid.toString(), false, false))
            .isExactlyInstanceOf(ProtectionFailure.class);

        when(trustAnchors.find(aaguid)).thenReturn(Set.of(new TrustAnchor(mock(X509Certificate.class), null)));
        when(entry.getStatusReports()).thenReturn(List.of());
        assertThatThrownBy(() -> trust.verify(aaguid.toString(), false, false))
            .isExactlyInstanceOf(ProtectionFailure.class);
    }
}
