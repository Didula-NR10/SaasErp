package com.saaserp.erp.platform.tenancy.application;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.*;

/**
 * One bounded delivery. No scheduler, Spring registration, privileged credentials or HTTP.
 * The store supplies durable PostgreSQL authority; Java progress never substitutes for it.
 */
public final class TenantProvisioningWorker {
    private static final Duration MINIMUM_LEASE = Duration.ofSeconds(20);
    private static final Duration MAXIMUM_STEP = Duration.ofSeconds(15);
    public enum Result { IDLE, COMPLETED, REVIEW, RETRY, QUARANTINED, BLOCKED }
    private final TenantProvisioningStore store;

    public TenantProvisioningWorker(TenantProvisioningStore store) {
        this.store = Objects.requireNonNull(store);
    }

    public Result runOnce() {
        Claim claim;
        try {
            Optional<Claim> candidate = store.claim();
            if (candidate.isEmpty()) return Result.IDLE;
            claim = candidate.orElseThrow();
        } catch (RuntimeException unavailable) {
            return Result.BLOCKED;
        }
        Attempt attempt = null;
        boolean terminalWriteStarted = false;
        try {
            var receipt = store.receipt(claim);
            if (receipt.isPresent()) return result(receipt.orElseThrow());
            if (!store.fencePrevious(claim)) return Result.BLOCKED;
            attempt = Objects.requireNonNull(store.prepare(claim));
            if (!claim.equals(attempt.claim())) return Result.BLOCKED;
            var progress = Objects.requireNonNull(store.reconcile(attempt));
            if (progress == Progress.QUARANTINED) {
                terminalWriteStarted = true;
                return quarantine(attempt);
            }
            if (progress == Progress.RESUMABLE) store.migrate(attempt, MINIMUM_LEASE, MAXIMUM_STEP);
            // Even a completed migration can leave a live session; prove quiescence before
            // relying on its history, issuing replacement work, or granting runtime access.
            if (!store.fenceMigration(attempt)) return Result.BLOCKED;
            progress = Objects.requireNonNull(store.reconcile(attempt));
            if (progress == Progress.QUARANTINED) {
                terminalWriteStarted = true;
                return quarantine(attempt);
            }
            if (progress != Progress.MIGRATED) {
                terminalWriteStarted = true;
                return retry(claim);
            }
            terminalWriteStarted = true;
            return result(Objects.requireNonNull(store.finalizeAtomically(attempt)));
        } catch (ClaimQuarantined quarantined) {
            return Result.QUARANTINED;
        } catch (RuntimeException uncertain) {
            // An exception does not distinguish rollback from a lost commit response.
            // Read the immutable receipt before considering the bounded retry path.
            try {
                var receipt = store.receipt(claim);
                if (receipt.isPresent()) return result(receipt.orElseThrow());
                if (terminalWriteStarted || attempt == null || !claim.equals(attempt.claim())) return Result.BLOCKED;
                if (!store.fenceMigration(attempt)) return Result.BLOCKED;
                var progress = Objects.requireNonNull(store.reconcile(attempt));
                if (progress == Progress.QUARANTINED) return quarantine(attempt);
                return retry(claim);
            } catch (RuntimeException unavailable) {
                // Leave the durable lease/recovery record intact. A future executor must
                // perform the full fence/reconciliation protocol; no blind financial replay.
                return Result.BLOCKED;
            }
        }
    }

    private Result quarantine(Attempt attempt) {
        store.quarantine(attempt);
        return Result.QUARANTINED;
    }
    private Result retry(Claim claim) {
        store.retry(claim);
        return Result.RETRY;
    }
    private static Result result(Finalization receipt) {
        return switch (receipt) {
            case COMPLETED -> Result.COMPLETED;
            case REVIEW -> Result.REVIEW;
            case QUARANTINED -> Result.QUARANTINED;
        };
    }
}
