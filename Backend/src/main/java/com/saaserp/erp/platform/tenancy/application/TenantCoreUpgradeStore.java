package com.saaserp.erp.platform.tenancy.application;

import java.util.Optional;
import java.util.UUID;

/** Independent privileged core jobs. No order, payment, subscription mutation or client-selected tenant. */
public interface TenantCoreUpgradeStore {
    record UpgradeClaim(UUID job, UUID token, UUID previousCredential, boolean exhausted) {
        public UpgradeClaim { java.util.Objects.requireNonNull(job);java.util.Objects.requireNonNull(token); }
        @Override public String toString(){return "CoreUpgradeClaim[REDACTED]";}
    }
    enum UpgradeProgress { RESUMABLE, MIGRATED, QUARANTINED }
    Optional<UpgradeClaim> claimUpgrade();
    Optional<String> upgradeReceipt(UpgradeClaim claim);
    void fenceUpgrade(UpgradeClaim claim, UUID credential);
    UpgradeProgress inspectUpgrade(UpgradeClaim claim);
    UUID prepareUpgrade(UpgradeClaim claim);
    void migrateUpgrade(UpgradeClaim claim,UUID credential);
    void finishUpgrade(UpgradeClaim claim,String outcome);
}
