package com.saaserp.erp.platform.billing.infrastructure;

import com.saaserp.erp.platform.billing.application.PaymentGateway;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
    name = "app.billing.simulator.enabled", havingValue = "true")
public final class SimulatorPaymentGateway implements PaymentGateway {
    private final ConcurrentHashMap<String, ProviderRecord> records = new ConcurrentHashMap<>();
    private final String environment;
    private final Clock clock;
    private final ObjectMapper objectMapper;
    private final HmacPaymentEventAuthenticator authenticator;

    public SimulatorPaymentGateway(
            @org.springframework.beans.factory.annotation.Value(
                "${app.billing.simulator.environment:TEST}") String environment,
            Clock clock, ObjectMapper objectMapper,
            HmacPaymentEventAuthenticator authenticator) {
        this.environment = environment;
        this.clock = clock;
        this.objectMapper = objectMapper;
        this.authenticator = authenticator;
    }

    @Override
    public String providerCode() {
        return "INTERNAL_SIMULATOR";
    }

    @Override
    public String environment() {
        return environment;
    }

    @Override
    public CheckoutResult initiate(CheckoutRequest request) {
        if (request == null || request.providerOrderReference() == null
                || !request.providerOrderReference().matches("sim-[a-f0-9-]{36}")
                || request.amount() == null || request.amount().signum() <= 0
                || request.amount().scale() != 2 || !"LKR".equals(request.currency())) {
            throw new IllegalArgumentException("Invalid simulator checkout request");
        }
        ProviderRecord record = new ProviderRecord(request.amount(), request.currency(),
            "sim-txn-" + UUID.randomUUID(), "PENDING");
        if (records.putIfAbsent(request.providerOrderReference(), record) != null) {
            throw new IllegalStateException("Simulator order reference already exists");
        }
        return new CheckoutResult("PENDING", "ACCEPTED");
    }

    @Override
    public RetrievalResult retrieve(String providerOrderReference) {
        ProviderRecord record = records.get(providerOrderReference);
        if (record == null) {
            return new RetrievalResult(providerCode(), environment, providerOrderReference,
                null, null, null, "NOT_FOUND",
                evidenceDigest(providerOrderReference, null, null, null, "NOT_FOUND"));
        }
        return new RetrievalResult(providerCode(), environment, providerOrderReference,
            record.transactionReference(), record.amount(), record.currency(), record.state(),
            evidenceDigest(providerOrderReference, record.transactionReference(),
                record.amount(), record.currency(), record.state()));
    }

    public SignedPaymentEvent settleAndSignEvent(String providerOrderReference, String state) {
        if (state == null || !java.util.Set.of("SUCCEEDED", "FAILED", "CANCELLED").contains(state)) {
            throw new IllegalArgumentException("Invalid simulator settlement state");
        }
        ProviderRecord record = records.compute(providerOrderReference, (reference, existing) -> {
            if (existing == null) throw new IllegalArgumentException("Simulator attempt not found");
            return new ProviderRecord(existing.amount(), existing.currency(),
                existing.transactionReference(), state);
        });
        return signEvent(providerOrderReference, record);
    }

    public SignedPaymentEvent settleAsDistinctSuccessfulTransactionAndSignEvent(
            String providerOrderReference) {
        ProviderRecord record = records.compute(providerOrderReference, (reference, existing) -> {
            if (existing == null) throw new IllegalArgumentException("Simulator attempt not found");
            return new ProviderRecord(existing.amount(), existing.currency(),
                "sim-txn-" + UUID.randomUUID(), "SUCCEEDED");
        });
        return signEvent(providerOrderReference, record);
    }

    private SignedPaymentEvent signEvent(String providerOrderReference, ProviderRecord record) {
        Instant issuedAt = clock.instant();
        HmacPaymentEventAuthenticator.SimulatorEventPayload payload =
            new HmacPaymentEventAuthenticator.SimulatorEventPayload(
                UUID.randomUUID().toString(), issuedAt, providerOrderReference,
                record.transactionReference(), record.amount(), record.currency(), record.state());
        try {
            byte[] body = objectMapper.writeValueAsBytes(payload);
            return new SignedPaymentEvent(body, authenticator.keyId(), issuedAt,
                authenticator.signForSimulator(body, issuedAt));
        } catch (JacksonException invalid) {
            throw new IllegalStateException("Unable to serialize simulator event", invalid);
        }
    }

    private static String evidenceDigest(String reference, String transaction,
            BigDecimal amount, String currency, String state) {
        byte[] encoded;
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                write(output, reference);
                write(output, transaction);
                write(output, amount == null ? null : amount.toPlainString());
                write(output, currency);
                write(output, state);
            }
            encoded = bytes.toByteArray();
        } catch (IOException unavailable) {
            throw new IllegalStateException("Unable to digest simulator evidence", unavailable);
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encoded));
        } catch (java.security.NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 is unavailable", unavailable);
        }
    }

    private static void write(DataOutputStream output, String value) throws IOException {
        if (value == null) {
            output.writeInt(-1);
            return;
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        output.writeInt(bytes.length);
        output.write(bytes);
    }

    private record ProviderRecord(
            BigDecimal amount, String currency, String transactionReference, String state) { }

    public record SignedPaymentEvent(
            byte[] payload, String keyId, Instant issuedAt, String signature) {
        public SignedPaymentEvent { payload = payload == null ? null : payload.clone(); }
        @Override public byte[] payload() { return payload == null ? null : payload.clone(); }
        @Override public boolean equals(Object other) {
            return other instanceof SignedPaymentEvent event
                && java.util.Arrays.equals(payload, event.payload)
                && java.util.Objects.equals(keyId, event.keyId)
                && java.util.Objects.equals(issuedAt, event.issuedAt)
                && java.util.Objects.equals(signature, event.signature);
        }
        @Override public int hashCode() {
            return 31 * java.util.Objects.hash(keyId, issuedAt, signature) + java.util.Arrays.hashCode(payload);
        }
        @Override public String toString() { return "SignedPaymentEvent[REDACTED]"; }
    }
}
