package com.saaserp.erp.platform.administration.application;

import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class CustomerDecisionService {
    private final CustomerDecisionRepository repository;
    public CustomerDecisionService(CustomerDecisionRepository repository) { this.repository = repository; }

    public void decide(PlatformSessionContext session, UUID accountId, long expectedVersion,
                       String action, String reasonCode, String idempotencyDigest) {
        if (idempotencyDigest == null || !idempotencyDigest.matches("[0-9a-f]{64}")
                || reasonCode == null || !reasonCode.matches("[A-Z][A-Z0-9_]{1,47}")
                || !("APPROVE".equals(action) || "REJECT".equals(action))) {
            throw new IllegalArgumentException("Invalid decision");
        }
        if (!repository.decide(session, accountId, expectedVersion, action, reasonCode, idempotencyDigest)) {
            throw new IllegalStateException("Customer decision denied");
        }
    }
}
