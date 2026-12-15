package com.saaserp.erp.platform.tenancy.application;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Privileged, non-HTTP protocol. Implementations must obtain authority from the protected
 * billing claim, never from caller-selected company, schema, role, permission or SQL.
 * No implementation is registered until its PostgreSQL fencing and atomicity acceptance passes.
 */
public interface TenantProvisioningStore {
    record Claim(UUID event, UUID token) {
        public Claim { Objects.requireNonNull(event); Objects.requireNonNull(token); }
        @Override public String toString() { return "Claim[REDACTED]"; }
    }
    record Attempt(Claim claim, UUID id, long generation) {
        public Attempt {
            Objects.requireNonNull(claim); Objects.requireNonNull(id);
            if (generation < 1) throw new IllegalArgumentException("Invalid provisioning generation");
        }
        @Override public String toString() { return "Attempt[REDACTED]"; }
    }
    final class ClaimQuarantined extends RuntimeException {
        public ClaimQuarantined(){super("Tenant foundation is quarantined");}
    }
    enum Progress { RESUMABLE, MIGRATED, QUARANTINED }
    enum Finalization { COMPLETED, REVIEW, QUARANTINED }

    /** Existing five-claim/45-second outbox contract; commit before returning. */
    Optional<Claim> claim();

    /** Immutable receipt lookup only. Absence is not proof that an uncertain commit failed. */
    Optional<Finalization> receipt(Claim claim);

    /**
     * Commit NOLOGIN before terminating old exact-login/PID/backend-start sessions.
     * Return true only after confirming no old executor remains. Do not advance the
     * generation here. A false/unknown result must prevent replacement work.
     */
    boolean fencePrevious(Claim claim);

    /**
     * Reconcile actual ownership, objects, Flyway checksums and receipts after quiescence;
     * only then advance the durable generation, reserve/init through Stage 03 authorities
     * and bind this executor. Unknown schema/history/content must persist quarantine.
     */
    Attempt prepare(Claim claim);

    /** Durable actual-history inspection, not a Java completion flag. */
    Progress reconcile(Attempt attempt);

    /**
     * Stage a job-bound credential and execute only the approved transactional manifest.
     * The downstream database must recheck claim/generation/session on the executing
     * connection. Start only with at least minimumLease remaining. The whole operation,
     * including acquisition, locks, all statements, commit and cancellation, is bounded
     * by maximumStep. Never renew the billing lease, clean, repair or replay unknown work.
     */
    void migrate(Attempt attempt, Duration minimumLease, Duration maximumStep);

    /** Committed disable followed by termination and positively confirmed quiescence. */
    boolean fenceMigration(Attempt attempt);

    /**
     * ONE PostgreSQL transaction: ordered current-eligibility/readiness locks, fixed
     * tenant-owned grants, runtime activation, protected ingress publication, exact
     * 720-hour allocation, audit, immutable receipt and existing outbox acknowledgement.
     * REVIEW follows the existing billing contract without credential/ERP activation.
     * Never emulate this method with independent grant/ack transactions.
     */
    Finalization finalizeAtomically(Attempt attempt);

    /** Persist a product/shared-integrity quarantine, retaining all customer data. */
    void quarantine(Attempt attempt);

    /** Existing bounded false-readiness acknowledgement only; never fabricate payment. */
    void retry(Claim claim);
}
