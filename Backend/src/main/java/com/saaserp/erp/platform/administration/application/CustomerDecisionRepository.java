package com.saaserp.erp.platform.administration.application;

import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import java.util.UUID;

public interface CustomerDecisionRepository {
    boolean decide(PlatformSessionContext session, UUID accountId, long expectedVersion,
                   String action, String reasonCode, String idempotencyDigest);
}
