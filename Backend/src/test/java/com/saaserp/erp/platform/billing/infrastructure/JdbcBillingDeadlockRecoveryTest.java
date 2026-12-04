package com.saaserp.erp.platform.billing.infrastructure;

import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JdbcBillingDeadlockRecoveryTest {
    @Test
    void confirmedDeadlockRetriesRolledBackStatementAndReturnsCommittedResult() {
        var calls = new AtomicInteger();
        String result = JdbcBillingRepository.retryRolledBackStatement(() -> {
            if (calls.incrementAndGet() == 1) throw databaseFailure("40P01");
            return "committed";
        });
        assertThat(result).isEqualTo("committed");
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void repeatedDeadlockHasThreeAttemptLimit() {
        var calls = new AtomicInteger();
        var failure = databaseFailure("40P01");
        assertThatThrownBy(() -> JdbcBillingRepository.retryRolledBackStatement(() -> {
            calls.incrementAndGet(); throw failure;
        })).isSameAs(failure);
        assertThat(calls.get()).isEqualTo(3);
    }

    @Test
    void uncertainConnectionAndAuditFailuresAreNeverRetried() {
        for (String sqlState : new String[]{"08006", "P0001", "40001", "55P03"}) {
            var calls = new AtomicInteger();
            var failure = databaseFailure(sqlState);
            assertThatThrownBy(() -> JdbcBillingRepository.retryRolledBackStatement(() -> {
                calls.incrementAndGet(); throw failure;
            })).isSameAs(failure);
            assertThat(calls.get()).isOne();
        }
    }

    @Test
    void enclosingTransactionIsNotRetriedAsIndividualStatement() {
        var calls = new AtomicInteger();
        var failure = databaseFailure("40P01");
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(() -> JdbcBillingRepository.retryRolledBackStatement(() -> {
                calls.incrementAndGet(); throw failure;
            })).isSameAs(failure);
            assertThat(calls.get()).isOne();
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }

    private static PessimisticLockingFailureException databaseFailure(String state) {
        return new PessimisticLockingFailureException("Synthetic database failure",
            new SQLException("Synthetic database failure", state));
    }
}
