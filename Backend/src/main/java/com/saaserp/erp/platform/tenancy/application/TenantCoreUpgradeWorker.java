package com.saaserp.erp.platform.tenancy.application;

import java.util.Objects;
import java.util.UUID;

/** One bounded delivery. Receipt/quiescence is authoritative, never a Java success flag. */
public final class TenantCoreUpgradeWorker {
    public enum Result { IDLE, COMPLETED, RETRY, QUARANTINED, BLOCKED }
    private final TenantCoreUpgradeStore store;
    public TenantCoreUpgradeWorker(TenantCoreUpgradeStore store){this.store=Objects.requireNonNull(store);}
    public Result runOnce() {
        TenantCoreUpgradeStore.UpgradeClaim claim;
        try{var candidate=store.claimUpgrade();if(candidate.isEmpty())return Result.IDLE;claim=candidate.orElseThrow();}
        catch(RuntimeException unavailable){return Result.BLOCKED;}
        UUID credential=claim.previousCredential();
        try {
            var receipt=store.upgradeReceipt(claim);if(receipt.isPresent())return Result.valueOf(receipt.orElseThrow());
            if(credential!=null)store.fenceUpgrade(claim,credential);
            if(claim.exhausted()){store.finishUpgrade(claim,"QUARANTINED");return Result.QUARANTINED;}
            var progress=store.inspectUpgrade(claim);
            if(progress==TenantCoreUpgradeStore.UpgradeProgress.QUARANTINED){store.finishUpgrade(claim,"QUARANTINED");return Result.QUARANTINED;}
            if(progress==TenantCoreUpgradeStore.UpgradeProgress.RESUMABLE){
                credential=Objects.requireNonNull(store.prepareUpgrade(claim));store.migrateUpgrade(claim,credential);store.fenceUpgrade(claim,credential);
            }
            if(store.inspectUpgrade(claim)!=TenantCoreUpgradeStore.UpgradeProgress.MIGRATED)throw new IllegalStateException("Core upgrade needs reconciliation");
            store.finishUpgrade(claim,"COMPLETED");return Result.COMPLETED;
        } catch(RuntimeException uncertain) {
            try {
                var receipt=store.upgradeReceipt(claim);if(receipt.isPresent())return Result.valueOf(receipt.orElseThrow());
                if(credential!=null)store.fenceUpgrade(claim,credential);
                var progress=store.inspectUpgrade(claim);
                if(progress==TenantCoreUpgradeStore.UpgradeProgress.MIGRATED){store.finishUpgrade(claim,"COMPLETED");return Result.COMPLETED;}
                if(progress==TenantCoreUpgradeStore.UpgradeProgress.QUARANTINED){store.finishUpgrade(claim,"QUARANTINED");return Result.QUARANTINED;}
                store.finishUpgrade(claim,"RETRY");return Result.RETRY;
            }catch(RuntimeException blocked){return Result.BLOCKED;}
        }
    }
}
