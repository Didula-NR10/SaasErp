package com.saaserp.erp.platform.membership.domain;

public enum MembershipOperation {
    SUSPEND("ACTIVE", "SUSPENDED", "company.members.suspend"),
    REACTIVATE("SUSPENDED", "ACTIVE", "company.members.suspend"),
    REMOVE(null, "REMOVED", "company.members.remove");

    private final String expectedStatus;
    private final String requestedStatus;
    private final String permission;

    MembershipOperation(String expectedStatus, String requestedStatus, String permission) {
        this.expectedStatus = expectedStatus;
        this.requestedStatus = requestedStatus;
        this.permission = permission;
    }

    public String expectedStatus() { return expectedStatus; }
    public String requestedStatus() { return requestedStatus; }
    public String permission() { return permission; }

    public boolean accepts(String current) {
        return this == REMOVE ? "ACTIVE".equals(current) || "SUSPENDED".equals(current)
            : expectedStatus.equals(current);
    }
}
