package com.saaserp.erp.platform.administration;

import java.util.UUID;

public final class PolicyChangeDtos {
    private PolicyChangeDtos() {}
    public record Request(boolean manualApprovalRequired,long expectedVersion,
        UUID stepUpId,String idempotencyKey){}
    public record Approval(UUID approvalId,UUID stepUpId){}
}
