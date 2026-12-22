package com.saaserp.erp.platform.tenancy.application;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class TenantCoreUpgradeWorkerTest {
    private final TenantCoreUpgradeStore store=mock(TenantCoreUpgradeStore.class);
    private final UUID credential=UUID.randomUUID();
    private final TenantCoreUpgradeStore.UpgradeClaim claim=new TenantCoreUpgradeStore.UpgradeClaim(UUID.randomUUID(),UUID.randomUUID(),null,false);
    private TenantCoreUpgradeWorker claimed() {
        when(store.claimUpgrade()).thenReturn(Optional.of(claim));when(store.upgradeReceipt(claim)).thenReturn(Optional.empty());
        return new TenantCoreUpgradeWorker(store);
    }
    @Test void idleAndUnavailableClaimDoNotPrepareCredentials(){
        when(store.claimUpgrade()).thenReturn(Optional.empty());assertEquals(TenantCoreUpgradeWorker.Result.IDLE,new TenantCoreUpgradeWorker(store).runOnce());
        when(store.claimUpgrade()).thenThrow(new IllegalStateException());assertEquals(TenantCoreUpgradeWorker.Result.BLOCKED,new TenantCoreUpgradeWorker(store).runOnce());
        verify(store,never()).prepareUpgrade(any());
    }
    @Test void independentMigrationFencesBeforeInspectAndCompletesOnce(){
        var worker=claimed();when(store.inspectUpgrade(claim)).thenReturn(TenantCoreUpgradeStore.UpgradeProgress.RESUMABLE,TenantCoreUpgradeStore.UpgradeProgress.MIGRATED);
        when(store.prepareUpgrade(claim)).thenReturn(credential);assertEquals(TenantCoreUpgradeWorker.Result.COMPLETED,worker.runOnce());
        var order=inOrder(store);order.verify(store).prepareUpgrade(claim);order.verify(store).migrateUpgrade(claim,credential);
        order.verify(store).fenceUpgrade(claim,credential);order.verify(store).inspectUpgrade(claim);order.verify(store).finishUpgrade(claim,"COMPLETED");
    }
    @Test void validReceiptPreventsAnyMigrationOrGrantReplay(){
        var worker=claimed();when(store.upgradeReceipt(claim)).thenReturn(Optional.of("COMPLETED"));
        assertEquals(TenantCoreUpgradeWorker.Result.COMPLETED,worker.runOnce());verify(store,never()).prepareUpgrade(any());verify(store,never()).finishUpgrade(any(),anyString());
    }
    @Test void recoveredCompletedHistoryNeedsNoReplacementCredential(){
        var recovered=new TenantCoreUpgradeStore.UpgradeClaim(claim.job(),claim.token(),credential,false);
        when(store.claimUpgrade()).thenReturn(Optional.of(recovered));when(store.upgradeReceipt(recovered)).thenReturn(Optional.empty());
        when(store.inspectUpgrade(recovered)).thenReturn(TenantCoreUpgradeStore.UpgradeProgress.MIGRATED);
        assertEquals(TenantCoreUpgradeWorker.Result.COMPLETED,new TenantCoreUpgradeWorker(store).runOnce());
        var order=inOrder(store);order.verify(store).fenceUpgrade(recovered,credential);order.verify(store,times(2)).inspectUpgrade(recovered);
        order.verify(store).finishUpgrade(recovered,"COMPLETED");verify(store,never()).prepareUpgrade(any());
    }
    @Test void uncertainQuiescenceBlocksReplacementAndCompletion(){
        var recovered=new TenantCoreUpgradeStore.UpgradeClaim(claim.job(),claim.token(),credential,false);
        when(store.claimUpgrade()).thenReturn(Optional.of(recovered));when(store.upgradeReceipt(recovered)).thenReturn(Optional.empty());
        doThrow(new IllegalStateException()).when(store).fenceUpgrade(recovered,credential);
        assertEquals(TenantCoreUpgradeWorker.Result.BLOCKED,new TenantCoreUpgradeWorker(store).runOnce());
        verify(store,never()).prepareUpgrade(any());verify(store,never()).finishUpgrade(any(),anyString());
    }
    @Test void lostFinishResponseUsesReceiptInsteadOfReposting(){
        var worker=claimed();when(store.inspectUpgrade(claim)).thenReturn(TenantCoreUpgradeStore.UpgradeProgress.MIGRATED);
        when(store.upgradeReceipt(claim)).thenReturn(Optional.empty(),Optional.of("COMPLETED"));
        doThrow(new IllegalStateException()).when(store).finishUpgrade(claim,"COMPLETED");
        assertEquals(TenantCoreUpgradeWorker.Result.COMPLETED,worker.runOnce());verify(store,times(1)).finishUpgrade(claim,"COMPLETED");
    }
    @Test void failedMigrationIsRevokedBeforeRetry(){
        var worker=claimed();when(store.inspectUpgrade(claim)).thenReturn(TenantCoreUpgradeStore.UpgradeProgress.RESUMABLE);
        when(store.prepareUpgrade(claim)).thenReturn(credential);doThrow(new IllegalStateException()).when(store).migrateUpgrade(claim,credential);
        assertEquals(TenantCoreUpgradeWorker.Result.RETRY,worker.runOnce());
        var order=inOrder(store);order.verify(store).fenceUpgrade(claim,credential);order.verify(store).inspectUpgrade(claim);order.verify(store).finishUpgrade(claim,"RETRY");
    }
    @Test void exhaustedAndCorruptWorkCannotOpenAnotherMigration(){
        var exhausted=new TenantCoreUpgradeStore.UpgradeClaim(claim.job(),claim.token(),credential,true);
        when(store.claimUpgrade()).thenReturn(Optional.of(exhausted));when(store.upgradeReceipt(exhausted)).thenReturn(Optional.empty());
        assertEquals(TenantCoreUpgradeWorker.Result.QUARANTINED,new TenantCoreUpgradeWorker(store).runOnce());
        verify(store).fenceUpgrade(exhausted,credential);verify(store).finishUpgrade(exhausted,"QUARANTINED");
        var worker=claimed();when(store.inspectUpgrade(claim)).thenReturn(TenantCoreUpgradeStore.UpgradeProgress.QUARANTINED);
        assertEquals(TenantCoreUpgradeWorker.Result.QUARANTINED,worker.runOnce());verify(store,never()).prepareUpgrade(any());
    }
}
