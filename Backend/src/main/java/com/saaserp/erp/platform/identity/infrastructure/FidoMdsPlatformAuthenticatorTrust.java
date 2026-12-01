package com.saaserp.erp.platform.identity.infrastructure;

import com.saaserp.erp.platform.identity.application.PlatformAuthenticatorMetadataState;
import com.saaserp.erp.platform.identity.application.PlatformAuthenticatorTrust;
import com.saaserp.erp.platform.identity.application.ProtectionFailure;
import com.saaserp.erp.platform.identity.domain.PlatformAuthenticatorAssurance;
import com.webauthn4j.anchor.TrustAnchorRepository;
import com.webauthn4j.data.AttachmentHint;
import com.webauthn4j.data.KeyProtectionType;
import com.webauthn4j.data.attestation.authenticator.AAGUID;
import com.webauthn4j.metadata.MetadataBLOBProvider;
import com.webauthn4j.metadata.data.MetadataBLOBPayloadEntry;
import com.webauthn4j.metadata.data.toc.AuthenticatorStatus;
import java.security.cert.TrustAnchor;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/** Enforces the platform's hardware assurance policy over signature-verified FIDO MDS data. */
public final class FidoMdsPlatformAuthenticatorTrust implements PlatformAuthenticatorTrust, TrustAnchorRepository {
    private static final Set<AuthenticatorStatus> ACCEPTED_STATUSES = Set.of(
        AuthenticatorStatus.FIDO_CERTIFIED,
        AuthenticatorStatus.FIDO_CERTIFIED_L1,
        AuthenticatorStatus.FIDO_CERTIFIED_L1_PLUS,
        AuthenticatorStatus.FIDO_CERTIFIED_L2,
        AuthenticatorStatus.FIDO_CERTIFIED_L2_PLUS,
        AuthenticatorStatus.FIDO_CERTIFIED_L3,
        AuthenticatorStatus.FIDO_CERTIFIED_L3_PLUS,
        AuthenticatorStatus.UPDATE_AVAILABLE
    );
    private static final Set<AuthenticatorStatus> CERTIFIED_STATUSES = Set.of(
        AuthenticatorStatus.FIDO_CERTIFIED,
        AuthenticatorStatus.FIDO_CERTIFIED_L1,
        AuthenticatorStatus.FIDO_CERTIFIED_L1_PLUS,
        AuthenticatorStatus.FIDO_CERTIFIED_L2,
        AuthenticatorStatus.FIDO_CERTIFIED_L2_PLUS,
        AuthenticatorStatus.FIDO_CERTIFIED_L3,
        AuthenticatorStatus.FIDO_CERTIFIED_L3_PLUS
    );
    private static final Set<KeyProtectionType> HARDWARE_PROTECTION = Set.of(
        KeyProtectionType.HARDWARE, KeyProtectionType.TEE, KeyProtectionType.SECURE_ELEMENT
    );

    private final MetadataBLOBProvider metadata;
    private final TrustAnchorRepository mdsTrustAnchors;
    private final PlatformAuthenticatorMetadataState metadataState;
    private final String trustAnchorDigest;
    private final Clock clock;

    public FidoMdsPlatformAuthenticatorTrust(MetadataBLOBProvider metadata, TrustAnchorRepository mdsTrustAnchors,
            PlatformAuthenticatorMetadataState metadataState, String trustAnchorDigest, Clock clock) {
        this.metadata = metadata;
        this.mdsTrustAnchors = mdsTrustAnchors;
        this.metadataState = metadataState;
        this.trustAnchorDigest = trustAnchorDigest;
        this.clock = clock;
    }

    @Override
    public PlatformAuthenticatorAssurance verify(String aaguidValue, boolean backupEligible, boolean backupState) {
        if (backupEligible || backupState || aaguidValue == null || aaguidValue.isBlank()) {
            throw new ProtectionFailure();
        }

        final AAGUID aaguid;
        try {
            aaguid = new AAGUID(aaguidValue);
        } catch (IllegalArgumentException invalid) {
            throw new ProtectionFailure(invalid);
        }
        if (AAGUID.ZERO.equals(aaguid) || AAGUID.NULL.equals(aaguid)) {
            throw new ProtectionFailure();
        }

        var blob = metadata.provide();
        var payload = blob.getPayload();
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        if (!blob.isValidSignature() || payload.getNo() == null || payload.getNo() < 1
                || payload.getNextUpdate() == null || !payload.getNextUpdate().isAfter(today)) {
            throw new ProtectionFailure();
        }
        String signatureDigest = signatureDigest(payload.getNo(), blob.getSignature());
        if (!metadataState.accept(payload.getNo(), payload.getNextUpdate(), signatureDigest, trustAnchorDigest)) {
            throw new ProtectionFailure();
        }

        List<MetadataBLOBPayloadEntry> matches = payload.getEntries().stream()
            .filter(entry -> aaguid.equals(entry.getAaguid()))
            .toList();
        if (matches.size() != 1) {
            throw new ProtectionFailure();
        }
        var statement = matches.getFirst().getMetadataStatement();
        var statusReports = matches.getFirst().getStatusReports();
        if (statement == null || !aaguid.equals(statement.getAaguid()) || statusReports == null || statusReports.isEmpty()
                || statusReports.stream().anyMatch(report -> !ACCEPTED_STATUSES.contains(report.getStatus()))
                || statusReports.stream().noneMatch(report -> CERTIFIED_STATUSES.contains(report.getStatus()))
                || statement.getAttestationRootCertificates() == null
                || statement.getAttestationRootCertificates().isEmpty()
                || mdsTrustAnchors.find(aaguid).isEmpty()) {
            throw new ProtectionFailure();
        }

        List<KeyProtectionType> keyProtection = statement.getKeyProtection();
        if (keyProtection == null || keyProtection.isEmpty()
                || keyProtection.stream().anyMatch(type -> !HARDWARE_PROTECTION.contains(type))) {
            throw new ProtectionFailure();
        }

        List<AttachmentHint> attachmentHints = statement.getAttachmentHint();
        boolean internal = attachmentHints != null && attachmentHints.contains(AttachmentHint.INTERNAL);
        boolean external = attachmentHints != null && attachmentHints.contains(AttachmentHint.EXTERNAL);
        if (internal == external) {
            throw new ProtectionFailure();
        }
        return internal ? PlatformAuthenticatorAssurance.PLATFORM_DEVICE_BOUND
            : PlatformAuthenticatorAssurance.EXTERNAL_FIDO2_DEVICE_BOUND;
    }

    @Override
    public Set<TrustAnchor> find(AAGUID aaguid) {
        verify(aaguid.toString(), false, false);
        return mdsTrustAnchors.find(aaguid);
    }

    @Override
    public Set<TrustAnchor> find(byte[] attestationCertificateKeyIdentifier) {
        return Set.of();
    }

    private static String signatureDigest(int blobNumber, byte[] signature) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(blobNumber).array());
            return HexFormat.of().formatHex(digest.digest(signature));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required", impossible);
        }
    }
}
