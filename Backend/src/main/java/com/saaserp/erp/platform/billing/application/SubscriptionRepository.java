package com.saaserp.erp.platform.billing.application;

import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionRepository {
    UUID allocate(SessionGrant actor,UUID order);
    Optional<Status> status(SessionGrant actor,UUID order);
    boolean permits(SessionGrant actor,String permission,String product,String feature,long requestedTotal);
    boolean permitsLimit(SessionGrant actor,String permission,String product,Limit limit,long requestedTotal);
    enum Limit { EMPLOYEES, STORAGE_BYTES }
    record Status(UUID id,String product,UUID planVersionId,String state,Instant validFrom,Instant validUntil) { }
}
