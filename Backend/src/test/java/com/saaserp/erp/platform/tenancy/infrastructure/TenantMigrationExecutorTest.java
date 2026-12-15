package com.saaserp.erp.platform.tenancy.infrastructure;

import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.domain.TenantId;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TenantMigrationExecutorTest {
    private static CredentialBinding binding(CredentialBinding.Purpose purpose) {
        return new CredentialBinding(new TenantId(UUID.randomUUID()),"hich_erp_test",purpose,1,Instant.now().plusSeconds(60));
    }
    @Test void secretCopyFailureStillCancelsAndClosesWatchdog() {
        var scheduler=mock(ScheduledExecutorService.class);ScheduledFuture<?> timeout=mock(ScheduledFuture.class);
        doReturn(timeout).when(scheduler).schedule(any(Runnable.class),anyLong(),eq(TimeUnit.NANOSECONDS));
        try(var executors=mockStatic(Executors.class);var secret=new CredentialSecret(new char[]{'x'})) {
            executors.when(()->Executors.newSingleThreadScheduledExecutor(any(ThreadFactory.class))).thenReturn(scheduler);
            secret.close();
            var executor=new TenantMigrationExecutor((b,p)->{throw new AssertionError("Closed secret cannot reach connector");});
            assertThrows(IllegalStateException.class,()->executor.execute(UUID.randomUUID(),binding(CredentialBinding.Purpose.MIGRATION),secret,Duration.ofSeconds(15)));
            verify(timeout).cancel(false);verify(scheduler).shutdownNow();
        }
    }
    @Test void schedulingFailureClosesExecutorBeforeAnyConnectionIsOpened() {
        var scheduler=mock(ScheduledExecutorService.class);
        when(scheduler.schedule(any(Runnable.class),anyLong(),eq(TimeUnit.NANOSECONDS))).thenThrow(new RejectedExecutionException());
        try(var executors=mockStatic(Executors.class);var secret=new CredentialSecret(new char[]{'x'})) {
            executors.when(()->Executors.newSingleThreadScheduledExecutor(any(ThreadFactory.class))).thenReturn(scheduler);
            var executor=new TenantMigrationExecutor((b,p)->{throw new AssertionError("No deadline means no work");});
            assertThrows(RejectedExecutionException.class,()->executor.execute(UUID.randomUUID(),binding(CredentialBinding.Purpose.MIGRATION),secret,Duration.ofSeconds(15)));
            verify(scheduler).shutdownNow();
        }
    }
    @Test void connectorFailureWipesPasswordAndSuppressesSensitiveDiagnostics() {
        var copy=new AtomicReference<char[]>();
        var executor=new TenantMigrationExecutor((b,p)->{copy.set(p);throw new SQLException("credential diagnostic canary");});
        try(var secret=new CredentialSecret(new char[]{'x','y'})) {
            var failure=assertThrows(IllegalStateException.class,()->executor.execute(UUID.randomUUID(),binding(CredentialBinding.Purpose.MIGRATION),secret,Duration.ofSeconds(15)));
            assertArrayEquals(new char[2],copy.get());assertNull(failure.getCause());assertFalse(failure.toString().contains("canary"));
        }
    }
    @Test void rejectsWrongPurposeWrongBudgetAndTransactionalConnections() throws Exception {
        var connection=mock(Connection.class);
        var executor=new TenantMigrationExecutor((b,p)->connection);
        try(var secret=new CredentialSecret(new char[]{'x'})) {
            assertThrows(IllegalStateException.class,()->executor.execute(UUID.randomUUID(),binding(CredentialBinding.Purpose.RUNTIME),secret,Duration.ofSeconds(15)));
            assertThrows(IllegalStateException.class,()->executor.execute(UUID.randomUUID(),binding(CredentialBinding.Purpose.MIGRATION),secret,Duration.ofSeconds(14)));
            verifyNoInteractions(connection);
            assertThrows(IllegalStateException.class,()->executor.execute(UUID.randomUUID(),binding(CredentialBinding.Purpose.MIGRATION),secret,Duration.ofSeconds(15)));
            verify(connection).close();verify(connection,never()).prepareStatement(anyString());
        }
    }
    @Test void missingOrMismatchedLoginDatabaseAndProvisioningBindingCloseTheSession() throws Exception {
        for(String mode:new String[]{"no-identity","wrong-login","wrong-database","no-job","unbound-job"}){
            var connection=mock(Connection.class);when(connection.getAutoCommit()).thenReturn(true);
            when(connection.prepareStatement(anyString())).thenAnswer(call->{
                String sql=call.getArgument(0);var query=mock(PreparedStatement.class);var rows=mock(ResultSet.class);when(query.executeQuery()).thenReturn(rows);
                boolean identity=sql.contains("current_user=session_user");
                when(rows.next()).thenReturn(!(identity&&mode.equals("no-identity"))&&!(!identity&&mode.equals("no-job")));
                when(rows.getBoolean(1)).thenReturn(!(identity&&mode.equals("wrong-login"))&&!(!identity&&mode.equals("unbound-job")));
                when(rows.getBoolean(2)).thenReturn(!mode.equals("wrong-database"));return query;
            });
            var copied=new AtomicReference<char[]>();var executor=new TenantMigrationExecutor((b,p)->{copied.set(p);return connection;});
            try(var secret=new CredentialSecret(new char[]{'x'})){
                assertThrows(IllegalStateException.class,()->executor.execute(UUID.randomUUID(),binding(CredentialBinding.Purpose.MIGRATION),secret,Duration.ofSeconds(15)));
                verify(connection).close();assertArrayEquals(new char[1],copied.get());
            }
        }
    }
    @Test void expiredWatchdogPendingMigrationsAndFailedAbortNeverAttestSuccess() throws Exception {
        for(String mode:new String[]{"expired-before-open","pending","expired-during-migration"}){
            var scheduler=mock(ScheduledExecutorService.class);var timeout=mock(ScheduledFuture.class);var callback=new AtomicReference<Runnable>();
            doAnswer(call->{callback.set(call.getArgument(0));if(mode.equals("expired-before-open"))callback.get().run();return timeout;}).when(scheduler).schedule(any(Runnable.class),anyLong(),eq(TimeUnit.NANOSECONDS));
            var connection=mock(Connection.class);when(connection.getAutoCommit()).thenReturn(true);doThrow(new SQLException("private abort canary")).when(connection).abort(any());
            when(connection.prepareStatement(anyString())).thenAnswer(call->{
                String sql=call.getArgument(0);var query=mock(PreparedStatement.class);var rows=mock(ResultSet.class);when(query.executeQuery()).thenReturn(rows);when(rows.next()).thenReturn(true);when(rows.getBoolean(anyInt())).thenReturn(!sql.contains("to_regclass"));return query;
            });
            var configuration=mock(org.flywaydb.core.api.configuration.FluentConfiguration.class,RETURNS_SELF);var flyway=mock(org.flywaydb.core.Flyway.class);var information=mock(org.flywaydb.core.api.MigrationInfoService.class);
            when(configuration.load()).thenReturn(flyway);when(flyway.info()).thenReturn(information);when(information.pending()).thenReturn(mode.equals("pending")?new org.flywaydb.core.api.MigrationInfo[]{mock(org.flywaydb.core.api.MigrationInfo.class)}:new org.flywaydb.core.api.MigrationInfo[0]);
            if(mode.equals("expired-during-migration"))when(flyway.migrate()).thenAnswer(call->{callback.get().run();return null;});
            try(var executors=mockStatic(Executors.class);var migration=mockStatic(org.flywaydb.core.Flyway.class);var secret=new CredentialSecret(new char[]{'x'})){
                executors.when(()->Executors.newSingleThreadScheduledExecutor(any(ThreadFactory.class))).thenReturn(scheduler);migration.when(org.flywaydb.core.Flyway::configure).thenReturn(configuration);
                assertThrows(IllegalStateException.class,()->new TenantMigrationExecutor((b,p)->connection).execute(UUID.randomUUID(),binding(CredentialBinding.Purpose.MIGRATION),secret,Duration.ofSeconds(15)));
                verify(connection).close();verify(timeout).cancel(false);verify(scheduler).shutdownNow();
                if(mode.equals("expired-before-open"))verifyNoInteractions(flyway);else{verify(flyway).baseline();verify(flyway).migrate();verify(flyway).validate();}
                if(mode.equals("expired-during-migration"))verify(connection).abort(any());
            }
        }
    }

}
