package com.saaserp.erp.platform.identity.infrastructure;

import com.saaserp.erp.platform.identity.application.PlatformAuthenticatorMetadataState;
import com.saaserp.erp.platform.identity.application.PlatformAuthenticatorTrust;
import com.webauthn4j.anchor.TrustAnchorRepository;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.metadata.FidoMDS3MetadataBLOBProvider;
import com.webauthn4j.metadata.MetadataBLOBProvider;
import com.webauthn4j.metadata.anchor.MetadataBLOBBasedTrustAnchorRepository;
import com.webauthn4j.metadata.exception.MDSException;
import com.webauthn4j.verifier.attestation.statement.AttestationStatementVerifier;
import com.webauthn4j.verifier.attestation.statement.androidkey.AndroidKeyAttestationStatementVerifier;
import com.webauthn4j.verifier.attestation.statement.apple.AppleAnonymousAttestationStatementVerifier;
import com.webauthn4j.verifier.attestation.statement.packed.PackedAttestationStatementVerifier;
import com.webauthn4j.verifier.attestation.statement.tpm.TPMAttestationStatementVerifier;
import com.webauthn4j.verifier.attestation.statement.u2f.FIDOU2FAttestationStatementVerifier;
import com.webauthn4j.verifier.attestation.trustworthiness.certpath.DefaultCertPathTrustworthinessVerifier;
import com.webauthn4j.verifier.attestation.trustworthiness.self.DefaultSelfAttestationTrustworthinessVerifier;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.metadata.HttpClient;
import java.security.cert.TrustAnchor;

public final class PlatformAuthenticatorTrustConfiguration {
    private static final long MAX_METADATA_BYTES = 16L * 1024 * 1024;
    private static final java.net.http.HttpClient MDS_HTTP = java.net.http.HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .followRedirects(java.net.http.HttpClient.Redirect.NEVER)
        .build();

    private final PlatformAuthenticatorTrust policy;
    private final TrustAnchorRepository trustAnchors;

    private PlatformAuthenticatorTrustConfiguration(PlatformAuthenticatorTrust policy,
            TrustAnchorRepository trustAnchors) {
        this.policy = policy;
        this.trustAnchors = trustAnchors;
    }

    public static PlatformAuthenticatorTrustConfiguration create(String rootCertificatePath,
            PlatformAuthenticatorMetadataState metadataState, Clock clock) {
        if (rootCertificatePath == null || rootCertificatePath.isBlank()) {
            return new PlatformAuthenticatorTrustConfiguration(new UnavailablePlatformAuthenticatorTrust(),
                emptyTrustAnchors());
        }
        try {
            X509Certificate root = loadRootCertificate(Path.of(rootCertificatePath));
            MetadataBLOBProvider provider = new FidoMDS3MetadataBLOBProvider(new ObjectConverter(),
                "https://mds.fidoalliance.org/", new BoundedMdsHttpClient(), Set.of(new TrustAnchor(root, null)));
            TrustAnchorRepository anchors = new MetadataBLOBBasedTrustAnchorRepository(provider);
            String rootDigest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(root.getEncoded()));
            var policy = new FidoMdsPlatformAuthenticatorTrust(provider, anchors, metadataState, rootDigest, clock);
            return new PlatformAuthenticatorTrustConfiguration(policy, policy);
        } catch (IOException | java.security.GeneralSecurityException invalidConfiguration) {
            throw new IllegalStateException("Platform authenticator metadata trust configuration is invalid");
        }
    }

    public PlatformAuthenticatorTrust policy() {
        return policy;
    }

    public TrustAnchorRepository trustAnchors() {
        return trustAnchors;
    }

    public WebAuthnManager webAuthnManager() {
        var certPath = new DefaultCertPathTrustworthinessVerifier(trustAnchors);
        certPath.setRevocationCheckEnabled(true);
        var attestations = List.<AttestationStatementVerifier>of(
            new PackedAttestationStatementVerifier(),
            new FIDOU2FAttestationStatementVerifier(),
            new TPMAttestationStatementVerifier(),
            new AndroidKeyAttestationStatementVerifier(),
            new AppleAnonymousAttestationStatementVerifier()
        );
        return new WebAuthnManager(attestations, certPath,
            new DefaultSelfAttestationTrustworthinessVerifier(false),
            List.of(new PlatformAdminRegistrationAssuranceVerifier(policy)), List.of(), new ObjectConverter());
    }

    private static X509Certificate loadRootCertificate(Path path)
            throws IOException, java.security.cert.CertificateException {
        try (InputStream input = Files.newInputStream(path)) {
            var certificates = CertificateFactory.getInstance("X.509").generateCertificates(input);
            if (certificates.size() != 1 || !(certificates.iterator().next() instanceof X509Certificate certificate)) {
                throw new IllegalArgumentException("Expected one X.509 root certificate");
            }
            return certificate;
        }
    }

    private static TrustAnchorRepository emptyTrustAnchors() {
        return new TrustAnchorRepository() {
            @Override
            public Set<TrustAnchor> find(com.webauthn4j.data.attestation.authenticator.AAGUID aaguid) {
                return Set.of();
            }

            @Override
            public Set<TrustAnchor> find(byte[] attestationCertificateKeyIdentifier) {
                return Set.of();
            }
        };
    }

    private static final class BoundedMdsHttpClient implements HttpClient {
        @Override
        public Response fetch(String url) {
            if (!FidoMDS3MetadataBLOBProvider.DEFAULT_BLOB_ENDPOINT.equals(url)) {
                throw new MDSException("Unexpected FIDO metadata endpoint");
            }
            try {
                var request = HttpRequest.newBuilder(URI.create(FidoMDS3MetadataBLOBProvider.DEFAULT_BLOB_ENDPOINT))
                    .timeout(Duration.ofSeconds(10)).GET().build();
                var response = MDS_HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
                if (response.statusCode() != 200) {
                    response.body().close();
                    throw new MDSException("FIDO metadata service returned an unexpected status");
                }
                return new Response(response.statusCode(), new BoundedInputStream(response.body()));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new MDSException("FIDO metadata request was interrupted", interrupted);
            } catch (IOException failure) {
                throw new MDSException("FIDO metadata request failed", failure);
            }
        }
    }

    private static final class BoundedInputStream extends FilterInputStream {
        private long bytesRead;

        private BoundedInputStream(InputStream input) {
            super(input);
        }

        @Override
        public int read() throws IOException {
            if (bytesRead == MAX_METADATA_BYTES) {
                int extra = super.read();
                if (extra != -1) throw new IOException("FIDO metadata response exceeded the size limit");
                close();
                return -1;
            }
            int value = super.read();
            if (value == -1) close();
            else bytesRead++;
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (length == 0) return 0;
            long remaining = MAX_METADATA_BYTES - bytesRead;
            if (remaining == 0) {
                return read() == -1 ? -1 : throwSizeLimit();
            }
            int count = super.read(buffer, offset, (int) Math.min(length, remaining));
            if (count == -1) close();
            else bytesRead += count;
            return count;
        }

        private static int throwSizeLimit() throws IOException {
            throw new IOException("FIDO metadata response exceeded the size limit");
        }
    }
}
