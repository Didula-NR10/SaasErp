package com.saaserp.erp.config;

import java.sql.SQLException;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;

/** Preserves historical acknowledgements without changing applied V27 SQL or inventing READY evidence. */
public final class LegacyReadinessUpgrade implements Callback {
    private final String outbox;
    private final boolean isolatedFixture;

    public LegacyReadinessUpgrade() {
        outbox = "billing.provisioning_outbox";
        isolatedFixture = false;
    }

    /** Explicit, identifier-bounded seam for privileged, independently historied test fixtures. */
    public LegacyReadinessUpgrade(String fixtureId) {
        if (fixtureId == null || !fixtureId.matches("[a-f0-9]{16}")) {
            throw new IllegalArgumentException("Invalid isolated migration fixture");
        }
        outbox = "billing.p07e_" + fixtureId + "_outbox";
        isolatedFixture = true;
    }

    @Override
    public boolean supports(Event event, Context context) {
        if (event != Event.AFTER_EACH_MIGRATE_STATEMENT
                || !"billing".equals(context.getConfiguration().getDefaultSchema())
                || context.getMigrationInfo() == null
                || context.getMigrationInfo().getVersion() == null
                || !"27".equals(context.getMigrationInfo().getVersion().getVersion())
                || !"V27__billing_readiness_generation_fence.sql".equals(context.getMigrationInfo().getScript())
                || context.getStatement() == null) {
            return false;
        }
        String sql = context.getStatement().getSql().replaceAll("(?m)--[^\\r\\n]*", "")
                .replaceAll("\\s+", " ").trim().replaceFirst(";$", "");
        return sql.equals("ALTER TABLE " + outbox + " ADD COLUMN readiness_generation uuid");
    }

    @Override
    public boolean canHandleInTransaction(Event event, Context context) {
        return true;
    }

    @Override
    public void handle(Event event, Context context) {
        if (!supports(event, context)) return;
        try {
            var connection = context.getConnection();
            if (connection.getAutoCommit()) throw new SQLException("Transactional migration required", "25000");
            try (var query = connection.prepareStatement("""
                    SELECT current_user=session_user AND NOT rolsuper AND NOT rolcreaterole
                        AND NOT rolcreatedb AND NOT rolbypassrls
                        AND ((current_database()='hich_erp_test' AND current_user='hich_migrator_test')
                          OR (NOT ? AND current_database()='hich_erp' AND current_user='hich_migrator_dev'))
                    FROM pg_catalog.pg_roles WHERE rolname=current_user
                    """)) {
                query.setBoolean(1, isolatedFixture);
                try (var rows = query.executeQuery()) {
                    if (!rows.next() || !rows.getBoolean(1)) throw new SQLException("Migration identity rejected", "42501");
                }
            }
            try (var query = connection.createStatement()) {
                try (var rows = query.executeQuery("SELECT EXISTS(SELECT 1 FROM " + outbox
                        + " WHERE state='ACKNOWLEDGED' AND ack_token IS NULL)")) {
                    rows.next();
                    if (rows.getBoolean(1)) throw new SQLException("Historical acknowledgement requires review", "55000");
                }
                // Event identity is historical metadata, not proof of resource readiness.
                // No evidence row, acknowledgement token, state or paid period is changed.
                query.executeUpdate("UPDATE " + outbox + " SET readiness_generation=id"
                        + " WHERE state='ACKNOWLEDGED' AND readiness_generation IS NULL");
            }
        } catch (SQLException failure) {
            throw new FlywayException("Historical readiness metadata upgrade rejected", failure);
        }
    }

    @Override
    public String getCallbackName() {
        return "billing-v27-historical-acknowledgements";
    }
}
