package com.saaserp.erp.platform.billing.infrastructure;

import com.saaserp.erp.platform.billing.application.PaymentEventAuthenticator;
import com.saaserp.erp.platform.billing.application.VerifiedPaymentEvent;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
    name = "app.billing.simulator.enabled", havingValue = "true")
public final class HmacPaymentEventAuthenticator implements PaymentEventAuthenticator {
    private static final String ALGORITHM = "HmacSHA256";
    private static final String PROTOCOL = "HICH-PAYMENT-EVENT-V1";
    private static final Duration MAX_AGE = Duration.ofMinutes(5);
    private static final int MAX_PAYLOAD_BYTES = 16_384;
    private final SecretKeySpec key;
    private final String activeKeyId;
    private final String environment;
    private final Clock clock;
    private final ObjectMapper objectMapper;

    public HmacPaymentEventAuthenticator(
            @org.springframework.beans.factory.annotation.Value(
                "${app.billing.simulator.hmac-key:}") String encodedKey,
            @org.springframework.beans.factory.annotation.Value(
                "${app.billing.simulator.key-id:}") String activeKeyId,
            @org.springframework.beans.factory.annotation.Value(
                "${app.billing.simulator.environment:TEST}") String environment,
            @org.springframework.beans.factory.annotation.Value(
                "${app.runtime.environment:production}") String runtimeEnvironment,
            Clock clock, ObjectMapper objectMapper) {
        Objects.requireNonNull(encodedKey);
        String normalizedRuntime = runtimeEnvironment.toLowerCase(java.util.Locale.ROOT);
        if (!"development".equals(normalizedRuntime) && !"test".equals(normalizedRuntime)) {
            throw new IllegalStateException("The payment simulator is restricted to development and test");
        }
        String expectedEnvironment = "development".equals(normalizedRuntime)
            ? "DEVELOPMENT" : "TEST";
        if (!expectedEnvironment.equals(environment)
                || !activeKeyId.matches("[A-Za-z0-9._:-]{1,64}")) {
            throw new IllegalStateException("Invalid payment simulator configuration");
        }
        byte[] decoded;
        try {
            decoded = java.util.Base64.getDecoder().decode(encodedKey);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException("Invalid payment simulator key configuration", invalid);
        }
        if (decoded.length < 32) {
            throw new IllegalStateException("Payment simulator HMAC key must contain at least 256 bits");
        }
        this.key = new SecretKeySpec(decoded, ALGORITHM);
        this.activeKeyId = activeKeyId;
        this.environment = environment;
        this.clock = Objects.requireNonNull(clock);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        java.util.Arrays.fill(decoded, (byte) 0);
    }

    @Override
    public VerifiedPaymentEvent verify(
            byte[] rawPayload, String keyId, Instant issuedAt, String signature) {
        if (rawPayload == null || rawPayload.length == 0 || rawPayload.length > MAX_PAYLOAD_BYTES
                || keyId == null || !activeKeyId.equals(keyId) || issuedAt == null
                || signature == null || !signature.matches("[0-9a-f]{64}")) {
            throw new InvalidPaymentEvent();
        }
        Instant now = clock.instant();
        if (issuedAt.isBefore(now.minus(MAX_AGE)) || issuedAt.isAfter(now.plus(MAX_AGE))) {
            throw new InvalidPaymentEvent();
        }
        byte[] signed = frame(keyId, environment, issuedAt, rawPayload);
        byte[] expected = mac(signed);
        byte[] supplied;
        try {
            supplied = HexFormat.of().parseHex(signature);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidPaymentEvent();
        }
        if (!MessageDigest.isEqual(expected, supplied)) throw new InvalidPaymentEvent();

        final SimulatorEventPayload payload;
        try {
            payload = objectMapper.readValue(rawPayload, SimulatorEventPayload.class);
        } catch (JacksonException invalid) {
            throw new InvalidPaymentEvent();
        }
        if (payload.eventId() == null || !payload.eventId().matches("[A-Za-z0-9._:-]{1,128}")
                || !issuedAt.equals(payload.issuedAt())
                || payload.providerOrderReference() == null
                || !payload.providerOrderReference().matches("[A-Za-z0-9._:-]{1,128}")
                || (payload.providerTransactionReference() != null
                    && !payload.providerTransactionReference().matches("[A-Za-z0-9._:-]{1,128}"))
                || payload.amount() == null || payload.amount().signum() <= 0
                || payload.amount().scale() > 2 || !"LKR".equals(payload.currency())
                || !java.util.Set.of("PENDING", "SUCCEEDED", "FAILED", "CANCELLED")
                    .contains(payload.state())
                || ("SUCCEEDED".equals(payload.state())
                    && payload.providerTransactionReference() == null)) {
            throw new InvalidPaymentEvent();
        }
        return new VerifiedPaymentEvent(payload.eventId(), sha256(signed),
            sha256(rawPayload), activeKeyId, issuedAt, payload.providerOrderReference(),
            payload.providerTransactionReference(), payload.amount(), payload.currency(),
            payload.state());
    }

    String signForSimulator(byte[] rawPayload, Instant issuedAt) {
        return HexFormat.of().formatHex(
            mac(frame(activeKeyId, environment, issuedAt, rawPayload)));
    }

    String environment() {
        return environment;
    }

    String keyId() {
        return activeKeyId;
    }

    private byte[] frame(String keyId, String eventEnvironment, Instant issuedAt, byte[] payload) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream framed = new DataOutputStream(bytes)) {
                writePart(framed, PROTOCOL.getBytes(StandardCharsets.UTF_8));
                writePart(framed, keyId.getBytes(StandardCharsets.UTF_8));
                writePart(framed, eventEnvironment.getBytes(StandardCharsets.UTF_8));
                writePart(framed, issuedAt.toString().getBytes(StandardCharsets.UTF_8));
                writePart(framed, payload);
            }
            return bytes.toByteArray();
        } catch (IOException impossible) {
            throw new IllegalStateException("Unable to frame payment event", impossible);
        }
    }

    private static void writePart(DataOutputStream output, byte[] part) throws IOException {
        output.writeInt(part.length);
        output.write(part);
    }

    private byte[] mac(byte[] message) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return mac.doFinal(message);
        } catch (GeneralSecurityException unavailable) {
            throw new IllegalStateException("HMAC-SHA-256 is unavailable", unavailable);
        }
    }

    private static String sha256(byte[] input) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input));
        } catch (GeneralSecurityException unavailable) {
            throw new IllegalStateException("SHA-256 is unavailable", unavailable);
        }
    }

    record SimulatorEventPayload(
            String eventId,
            Instant issuedAt,
            String providerOrderReference,
            String providerTransactionReference,
            BigDecimal amount,
            String currency,
            String state) { }

    public static final class InvalidPaymentEvent extends RuntimeException { }
}
