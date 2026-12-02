package com.saaserp.erp.platform.billing.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface PaymentEventRepository {
    Receipt receive(String environment, VerifiedPaymentEvent event);

    List<ClaimedEvent> claim(UUID workerId, int limit);

    Completion complete(UUID receiptId, UUID workerId,
            PaymentGateway.RetrievalResult retrieval);

    record Receipt(UUID id, boolean duplicate, boolean conflict) { }

    record ClaimedEvent(
            UUID receiptId,
            String eventId,
            String environment,
            String providerOrderReference,
            String providerTransactionReference,
            BigDecimal amount,
            String currency,
            String state) { }

    record Completion(String processingState, String outcomeCode,
            String attemptState, UUID transactionId) { }
}
