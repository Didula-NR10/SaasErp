package com.saaserp.erp.config;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.flywaydb.core.api.callback.Statement;
import org.flywaydb.core.api.configuration.Configuration;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class LegacyReadinessUpgradeTest {
    private Context context(String sql) {
        var context = mock(Context.class);
        var configuration = mock(Configuration.class);
        var info = mock(MigrationInfo.class);
        var statement = mock(Statement.class);
        when(configuration.getDefaultSchema()).thenReturn("billing");
        when(info.getVersion()).thenReturn(MigrationVersion.fromVersion("27"));
        when(info.getScript()).thenReturn("V27__billing_readiness_generation_fence.sql");
        when(statement.getSql()).thenReturn(sql);
        when(context.getConfiguration()).thenReturn(configuration);
        when(context.getMigrationInfo()).thenReturn(info);
        when(context.getStatement()).thenReturn(statement);
        return context;
    }

    private Context canonicalContext() {
        return context("-- immutable V27 header\nALTER TABLE billing.provisioning_outbox\n"
                + " ADD COLUMN readiness_generation uuid;");
    }

    @Test
    void onlyExactBillingV27ColumnAdditionIsSupported() {
        var hook = new LegacyReadinessUpgrade();
        var c = canonicalContext();
        assertThat(hook.supports(Event.AFTER_EACH_MIGRATE_STATEMENT,c)).isTrue();
        for (var event : Event.values()) if (event != Event.AFTER_EACH_MIGRATE_STATEMENT)
            assertThat(hook.supports(event,c)).isFalse();
        for (String sql : new String[]{"ALTER TABLE public.provisioning_outbox ADD COLUMN readiness_generation uuid;",
                "ALTER TABLE billing.provisioning_outbox ADD COLUMN unrelated uuid;",
                "ALTER TABLE billing.provisioning_outbox ADD COLUMN readiness_generation uuid; SELECT 1;"})
            assertThat(hook.supports(Event.AFTER_EACH_MIGRATE_STATEMENT,context(sql))).isFalse();
        when(c.getConfiguration().getDefaultSchema()).thenReturn("platform");
        assertThat(hook.supports(Event.AFTER_EACH_MIGRATE_STATEMENT,c)).isFalse();
        when(c.getConfiguration().getDefaultSchema()).thenReturn("billing");
        when(c.getMigrationInfo().getVersion()).thenReturn(MigrationVersion.fromVersion("28"));
        assertThat(hook.supports(Event.AFTER_EACH_MIGRATE_STATEMENT,c)).isFalse();
        when(c.getMigrationInfo().getVersion()).thenReturn(MigrationVersion.fromVersion("27"));
        when(c.getMigrationInfo().getScript()).thenReturn("V27__unreviewed.sql");
        assertThat(hook.supports(Event.AFTER_EACH_MIGRATE_STATEMENT,c)).isFalse();
        when(c.getMigrationInfo().getScript()).thenReturn("V27__billing_readiness_generation_fence.sql");
        when(c.getStatement()).thenReturn(null);
        assertThat(hook.supports(Event.AFTER_EACH_MIGRATE_STATEMENT,c)).isFalse();
        when(c.getMigrationInfo().getVersion()).thenReturn(null);
        assertThat(hook.supports(Event.AFTER_EACH_MIGRATE_STATEMENT,c)).isFalse();
        when(c.getMigrationInfo()).thenReturn(null);
        assertThat(hook.supports(Event.AFTER_EACH_MIGRATE_STATEMENT,c)).isFalse();
    }

    @Test
    void autocommitIsRejectedBeforeAnyDatabaseMutation() throws Exception {
        var c = canonicalContext();
        var connection = mock(Connection.class);
        when(c.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        assertThatThrownBy(()->new LegacyReadinessUpgrade().handle(Event.AFTER_EACH_MIGRATE_STATEMENT,c))
                .isInstanceOf(FlywayException.class).hasCauseInstanceOf(SQLException.class);
        verify(connection,never()).prepareStatement(anyString());
        verify(connection,never()).createStatement();
    }

    @Test
    void fixtureTargetsAreStrictlyBoundedAndNotCanonicalTargets() {
        for (String id : new String[]{null,"abc","../../billing","0123456789abcde;"})
            assertThatIllegalArgumentException().isThrownBy(()->new LegacyReadinessUpgrade(id));
        var hook = new LegacyReadinessUpgrade("0123456789abcdef");
        var c = context("ALTER TABLE billing.p07e_0123456789abcdef_outbox ADD COLUMN readiness_generation uuid;");
        assertThat(hook.supports(Event.AFTER_EACH_MIGRATE_STATEMENT,c)).isTrue();
        assertThat(new LegacyReadinessUpgrade().supports(Event.AFTER_EACH_MIGRATE_STATEMENT,c)).isFalse();
        assertThat(hook.canHandleInTransaction(Event.AFTER_EACH_MIGRATE_STATEMENT,c)).isTrue();
        assertThat(hook.getCallbackName()).isEqualTo("billing-v27-historical-acknowledgements");
    }

    @Test
    void unrelatedEventsNeverAcquireAConnection() {
        var c = mock(Context.class);
        new LegacyReadinessUpgrade().handle(Event.BEFORE_MIGRATE,c);
        verify(c,never()).getConnection();
    }

    @Test
    void untrustedIdentityIsRejectedBeforeTheUpdate() throws Exception {
        var c = canonicalContext();
        var connection = mock(Connection.class);
        var query = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        when(c.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(query);
        when(query.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        when(rows.getBoolean(1)).thenReturn(false);
        assertThatThrownBy(()->new LegacyReadinessUpgrade().handle(Event.AFTER_EACH_MIGRATE_STATEMENT,c))
                .isInstanceOf(FlywayException.class).hasCauseInstanceOf(SQLException.class);
        verify(connection,never()).createStatement();
    }

    @Test
    void historicalAcknowledgementWithoutATokenRequiresReview() throws Exception {
        var c = canonicalContext();
        var connection = mock(Connection.class);
        var query = mock(PreparedStatement.class);
        var identity = mock(ResultSet.class);
        var statement = mock(java.sql.Statement.class);
        var invalid = mock(ResultSet.class);
        when(c.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(query);
        when(query.executeQuery()).thenReturn(identity);
        when(identity.next()).thenReturn(true);
        when(identity.getBoolean(1)).thenReturn(true);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(invalid);
        when(invalid.getBoolean(1)).thenReturn(true);
        assertThatThrownBy(()->new LegacyReadinessUpgrade().handle(Event.AFTER_EACH_MIGRATE_STATEMENT,c))
                .isInstanceOf(FlywayException.class).hasCauseInstanceOf(SQLException.class);
        verify(statement,never()).executeUpdate(anyString());
    }
}
