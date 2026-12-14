package com.saaserp.erp.platform.tenancy.application;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.saaserp.erp.platform.tenancy.application.TenantProvisioningStore.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Application protocol tests only; these do not certify PostgreSQL durability or human approval. */
class TenantProvisioningWorkerTest {
    TenantProvisioningStore store;
    TenantProvisioningWorker worker;
    final Claim claim = new Claim(UUID.randomUUID(), UUID.randomUUID());
    final Attempt attempt = new Attempt(claim, UUID.randomUUID(), 1);
    final IllegalStateException secret = new IllegalStateException("sensitive database response");

    @BeforeEach void setup() {
        store = mock(TenantProvisioningStore.class);
        worker = new TenantProvisioningWorker(store);
        when(store.claim()).thenReturn(Optional.of(claim));
        when(store.receipt(claim)).thenReturn(Optional.empty());
        when(store.fencePrevious(claim)).thenReturn(true);
        when(store.prepare(claim)).thenReturn(attempt);
        when(store.fenceMigration(attempt)).thenReturn(true);
        when(store.reconcile(attempt)).thenReturn(Progress.RESUMABLE, Progress.MIGRATED);
        when(store.finalizeAtomically(attempt)).thenReturn(Finalization.COMPLETED);
    }
    @Test void emptyQueueDoesNoPrivilegedWork() {
        when(store.claim()).thenReturn(Optional.empty());
        assertEquals(TenantProvisioningWorker.Result.IDLE, worker.runOnce());
        verify(store).claim(); verifyNoMoreInteractions(store);
    }
    @Test void unavailableClaimFailsClosed() {
        when(store.claim()).thenThrow(secret);
        assertEquals(TenantProvisioningWorker.Result.BLOCKED, worker.runOnce());
        verify(store).claim(); verifyNoMoreInteractions(store);
    }
    @Test void duplicateDeliveryReturnsImmutableReceiptWithoutWorkOrExtendingDates() {
        when(store.receipt(claim)).thenReturn(Optional.of(Finalization.COMPLETED));
        assertEquals(TenantProvisioningWorker.Result.COMPLETED, worker.runOnce());
        verify(store).claim(); verify(store).receipt(claim); verifyNoMoreInteractions(store);
    }
    @Test void reviewReplayCannotActivateResources() {
        when(store.receipt(claim)).thenReturn(Optional.of(Finalization.REVIEW));
        assertEquals(TenantProvisioningWorker.Result.REVIEW, worker.runOnce());
        verify(store, never()).prepare(any()); verify(store, never()).finalizeAtomically(any());
    }
    @Test void unquiescedPreviousExecutorPreventsGenerationAndDdl() {
        when(store.fencePrevious(claim)).thenReturn(false);
        assertEquals(TenantProvisioningWorker.Result.BLOCKED, worker.runOnce());
        verify(store, never()).prepare(any()); verify(store, never()).migrate(any(), any(), any());
        verify(store, never()).retry(any());
    }
    @Test void protocolEnforcesQuiescenceReconciliationAndOneAtomicFinalizationInOrder() {
        assertEquals(TenantProvisioningWorker.Result.COMPLETED, worker.runOnce());
        var order = inOrder(store);
        order.verify(store).claim(); order.verify(store).receipt(claim);
        order.verify(store).fencePrevious(claim); order.verify(store).prepare(claim);
        order.verify(store).reconcile(attempt);
        order.verify(store).migrate(attempt, Duration.ofSeconds(20), Duration.ofSeconds(15));
        order.verify(store).fenceMigration(attempt); order.verify(store).reconcile(attempt);
        order.verify(store).finalizeAtomically(attempt); order.verifyNoMoreInteractions();
    }
    @Test void reconciledCommittedMigrationIsNotReplayed() {
        when(store.reconcile(attempt)).thenReturn(Progress.MIGRATED);
        assertEquals(TenantProvisioningWorker.Result.COMPLETED, worker.runOnce());
        verify(store, never()).migrate(any(), any(), any());
        verify(store).fenceMigration(attempt); verify(store).finalizeAtomically(attempt);
    }
    @Test void unknownHistoryQuarantinesWithoutDdlOrFinancialAcknowledgement() {
        when(store.reconcile(attempt)).thenReturn(Progress.QUARANTINED);
        assertEquals(TenantProvisioningWorker.Result.QUARANTINED, worker.runOnce());
        verify(store).quarantine(attempt); verify(store, never()).migrate(any(), any(), any());
        verify(store, never()).finalizeAtomically(any()); verify(store, never()).retry(any());
    }
    @Test void existingDurableQuarantineNeverStartsAnotherMigration() {
        when(store.prepare(claim)).thenThrow(new ClaimQuarantined());
        assertEquals(TenantProvisioningWorker.Result.QUARANTINED,worker.runOnce());
        verify(store,never()).migrate(any(),any(),any());verify(store,never()).finalizeAtomically(any());
    }
    @Test void postMigrationUnknownHistoryQuarantines() {
        when(store.reconcile(attempt)).thenReturn(Progress.RESUMABLE, Progress.QUARANTINED);
        assertEquals(TenantProvisioningWorker.Result.QUARANTINED, worker.runOnce());
        verify(store).fenceMigration(attempt); verify(store).quarantine(attempt);
        verify(store, never()).finalizeAtomically(any());
    }
    @Test void unquiescedMigrationCannotGrantOrRetry() {
        when(store.fenceMigration(attempt)).thenReturn(false);
        assertEquals(TenantProvisioningWorker.Result.BLOCKED, worker.runOnce());
        verify(store, never()).finalizeAtomically(any()); verify(store, never()).retry(any());
    }
    @Test void incompleteVerifiedHistoryUsesExistingBoundedRetry() {
        when(store.reconcile(attempt)).thenReturn(Progress.RESUMABLE);
        assertEquals(TenantProvisioningWorker.Result.RETRY, worker.runOnce());
        verify(store).retry(claim); verify(store, never()).finalizeAtomically(any());
    }
    @Test void reviewResultIsPreserved() {
        when(store.finalizeAtomically(attempt)).thenReturn(Finalization.REVIEW);
        assertEquals(TenantProvisioningWorker.Result.REVIEW, worker.runOnce());
        verify(store, never()).retry(any());
    }
    @Test void lostCommitResponseReturnsReceiptAndNeverRepeatsFinalization() {
        when(store.finalizeAtomically(attempt)).thenThrow(secret);
        when(store.receipt(claim)).thenReturn(Optional.empty(), Optional.of(Finalization.COMPLETED));
        assertEquals(TenantProvisioningWorker.Result.COMPLETED, worker.runOnce());
        verify(store).finalizeAtomically(attempt); verify(store, never()).retry(any());
    }
    @Test void lostReviewResponseReturnsReviewReceipt() {
        when(store.finalizeAtomically(attempt)).thenThrow(secret);
        when(store.receipt(claim)).thenReturn(Optional.empty(), Optional.of(Finalization.REVIEW));
        assertEquals(TenantProvisioningWorker.Result.REVIEW, worker.runOnce());
        verify(store, never()).retry(any());
    }
    @Test void uncertainFinalizationWithoutReceiptCannotAssumeRollback() {
        when(store.finalizeAtomically(attempt)).thenThrow(secret);
        assertEquals(TenantProvisioningWorker.Result.BLOCKED, worker.runOnce());
        verify(store, never()).retry(any()); verify(store, times(1)).fenceMigration(attempt);
    }
    @Test void failedMigrationRequiresConfirmedQuiescenceAndHistoryBeforeRetry() {
        doThrow(secret).when(store).migrate(any(), any(), any());
        assertEquals(TenantProvisioningWorker.Result.RETRY, worker.runOnce());
        var order = inOrder(store);
        order.verify(store).migrate(any(), any(), any()); order.verify(store).receipt(claim);
        order.verify(store).fenceMigration(attempt); order.verify(store).reconcile(attempt);
        order.verify(store).retry(claim);
    }
    @Test void failedMigrationWithUnknownHistoryQuarantines() {
        doThrow(secret).when(store).migrate(any(), any(), any());
        when(store.reconcile(attempt)).thenReturn(Progress.RESUMABLE, Progress.QUARANTINED);
        assertEquals(TenantProvisioningWorker.Result.QUARANTINED, worker.runOnce());
        verify(store).quarantine(attempt); verify(store, never()).retry(any());
    }
    @Test void failedMigrationWithUnquiescedSessionCannotRetry() {
        doThrow(secret).when(store).migrate(any(), any(), any());
        when(store.fenceMigration(attempt)).thenReturn(false);
        assertEquals(TenantProvisioningWorker.Result.BLOCKED, worker.runOnce());
        verify(store, never()).retry(any());
    }
    @Test void failedPreparationCannotAssumeNoCommit() {
        when(store.prepare(claim)).thenThrow(secret);
        assertEquals(TenantProvisioningWorker.Result.BLOCKED, worker.runOnce());
        verify(store, never()).migrate(any(), any(), any()); verify(store, never()).retry(any());
    }
    @Test void unavailableRecoveryEvidenceFailsClosedWithoutLeakingCause() {
        doThrow(secret).when(store).migrate(any(), any(), any());
        when(store.receipt(claim)).thenReturn(Optional.empty()).thenThrow(secret);
        assertEquals(TenantProvisioningWorker.Result.BLOCKED, worker.runOnce());
        verify(store, never()).retry(any()); verify(store, never()).finalizeAtomically(any());
    }
    @Test void failureReadingReceiptDoesNotStartWork() {
        when(store.receipt(claim)).thenThrow(secret);
        assertEquals(TenantProvisioningWorker.Result.BLOCKED, worker.runOnce());
        verify(store, never()).prepare(any()); verify(store, never()).retry(any());
    }
    @Test void substitutedClaimCannotDriveOtherTenantWork() {
        when(store.prepare(claim)).thenReturn(new Attempt(new Claim(UUID.randomUUID(), UUID.randomUUID()), UUID.randomUUID(), 2));
        assertEquals(TenantProvisioningWorker.Result.BLOCKED, worker.runOnce());
        verify(store, never()).reconcile(any()); verify(store, never()).retry(any());
    }
    @Test void corruptNullPreparationCannotDriveWork() {
        when(store.prepare(claim)).thenReturn(null);
        assertEquals(TenantProvisioningWorker.Result.BLOCKED, worker.runOnce());
        verify(store, never()).migrate(any(), any(), any());
    }
    @Test void failedRetryRemainsBlockedAndNeverActivates() {
        when(store.reconcile(attempt)).thenReturn(Progress.RESUMABLE);
        doThrow(secret).when(store).retry(claim);
        assertEquals(TenantProvisioningWorker.Result.BLOCKED, worker.runOnce());
        verify(store, never()).finalizeAtomically(any()); verify(store, times(1)).retry(claim);
    }
    @Test void failedQuarantineCannotRetryOrMutateAgain() {
        when(store.reconcile(attempt)).thenReturn(Progress.QUARANTINED);
        doThrow(secret).when(store).quarantine(attempt);
        assertEquals(TenantProvisioningWorker.Result.BLOCKED, worker.runOnce());
        verify(store, times(1)).quarantine(attempt); verify(store, never()).retry(any());
        verify(store, never()).finalizeAtomically(any());
    }
    @Test void invalidStoreCannotBeConstructed() { assertThrows(NullPointerException.class, () -> new TenantProvisioningWorker(null)); }
    @Test void identifiersAreValidatedAndRedacted() {
        assertThrows(NullPointerException.class, () -> new Claim(null, UUID.randomUUID()));
        assertThrows(NullPointerException.class, () -> new Claim(UUID.randomUUID(), null));
        assertThrows(NullPointerException.class, () -> new Attempt(null, UUID.randomUUID(), 1));
        assertThrows(NullPointerException.class, () -> new Attempt(claim, null, 1));
        assertThrows(IllegalArgumentException.class, () -> new Attempt(claim, UUID.randomUUID(), 0));
        assertEquals("Claim[REDACTED]", claim.toString());
        assertEquals("Attempt[REDACTED]", attempt.toString());
    }
}
