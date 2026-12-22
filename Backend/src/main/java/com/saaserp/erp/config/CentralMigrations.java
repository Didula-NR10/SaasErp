package com.saaserp.erp.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.MigrationState;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/** Standalone central migrations: no Spring context, HTTP or scheduled workers. */
public final class CentralMigrations {
    private CentralMigrations() { }

    public static String manifest(String schema) throws Exception {
        if (!schema.equals("platform") && !schema.equals("billing")) throw new IllegalArgumentException();
        var resources = new PathMatchingResourcePatternResolver()
                .getResources("classpath*:db/migration/" + schema + "/V*__*.sql");
        Arrays.sort(resources, java.util.Comparator.comparing(org.springframework.core.io.Resource::getFilename));
        if (resources.length == 0) throw new IllegalStateException("Missing central migrations");
        var digest = MessageDigest.getInstance("SHA-256");
        for (var resource : resources) {
            digest.update(resource.getFilename().getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            try (var input = resource.getInputStream()) { digest.update(input.readAllBytes()); }
            digest.update((byte) 0);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    public static void run(String database, Map<String, String> environment) throws Exception {
        var target = CentralSchemaBootstrap.Target.forDatabase(database);
        var source = CentralSchemaBootstrap.dataSource(target, environment);
        try (var fence = source.getConnection(); var lock = fence.createStatement()) {
            lock.setQueryTimeout(5);
            try (var rows = lock.executeQuery("SELECT pg_try_advisory_lock(702002)")) {
                rows.next();
                if (!rows.getBoolean(1)) throw new IllegalStateException("Central migration already executing");
            }
            try (var identity = fence.prepareStatement("SELECT current_user = ? AND current_user = session_user "
                    + "AND NOT rolsuper AND NOT rolcreaterole AND NOT rolcreatedb AND NOT rolbypassrls "
                    + "FROM pg_roles WHERE rolname = current_user")) {
                identity.setString(1, target.migrator);
                try (var rows = identity.executeQuery()) {
                    if (!rows.next() || !rows.getBoolean(1)) throw new IllegalStateException("Invalid migration identity");
                }
            }
        // Invalidate BOTH streams before attempting any migration.
        for (String schema : new String[]{"platform", "billing"}) {
            try (var c = source.getConnection(); var statement = c.prepareStatement("SELECT to_regclass(?) IS NOT NULL")) {
                statement.setString(1, schema + ".runtime_compatibility");
                try (var rows = statement.executeQuery()) {
                    rows.next();
                    if (rows.getBoolean(1)) try (var clear = c.createStatement()) {
                        clear.executeUpdate(schema.equals("platform") ? "DELETE FROM platform.runtime_compatibility" : "DELETE FROM billing.runtime_compatibility");
                    }
                }
            }
        }
        var platform = CentralSchemaBootstrap.migration(source, "platform");
        var billing = CentralSchemaBootstrap.migration(source, "billing");
        migrateInDependencyOrder(platform, billing, platformFoundation(platform));
        String core=environment.getOrDefault("MIGRATION_ERP_CORE","false");
        if(!java.util.Set.of("true","false").contains(core))throw new IllegalArgumentException("Explicit core migration selection required");
        if(core.equals("true"))CoreSchemaMigrations.run(source);
        for (var flyway : new Flyway[]{platform, billing}) {
            flyway.validate();
            if (flyway.info().pending().length != 0) throw new IllegalStateException("Unverified migrations");
            verifyMigrationStates(flyway.info().all(), target.migrator);
        }
        try (var c = source.getConnection()) {
            c.setAutoCommit(false);
            for (String schema : new String[]{"platform", "billing"}) {
                try (var statement = c.prepareStatement(schema.equals("platform")
                        ? "INSERT INTO platform.runtime_compatibility(singleton, manifest, history) VALUES(true, ?, platform.central_history_fingerprint()) ON CONFLICT(singleton) DO UPDATE SET manifest=EXCLUDED.manifest, history=EXCLUDED.history"
                        : "INSERT INTO billing.runtime_compatibility(singleton, manifest, history) VALUES(true, ?, billing.central_history_fingerprint()) ON CONFLICT(singleton) DO UPDATE SET manifest=EXCLUDED.manifest, history=EXCLUDED.history")) {
                    statement.setString(1, manifest(schema));
                    statement.executeUpdate();
                }
            }
            c.commit();
        }
        } // Closing the fence connection releases the session advisory lock on every outcome.
    }

    static Flyway platformFoundation(Flyway platform) {
        // Billing activation references platform V41; platform V42 SQL needs billing V16.
        return Flyway.configure().configuration(platform.getConfiguration()).target("41").load();
    }

    static void migrateInDependencyOrder(Flyway platform, Flyway billing, Flyway foundation) {
        var current = platform.info().current();
        // Never apply a lower target to an already upgraded (for example V48) database.
        if (current == null || current.getVersion() == null
                || current.getVersion().compareTo(MigrationVersion.fromVersion("41")) < 0) {
            foundation.migrate();
        }
        billing.migrate();
        platform.migrate();
    }

    static void verifyMigrationStates(MigrationInfo[] migrations, String migrator) {
        // The explicit V1 bootstrap records BASELINE and intentionally ignores its SQL file.
        // Match the existing bootstrap history contract before accepting that one resolved file.
        boolean approvedBaseline = Arrays.stream(migrations).anyMatch(info ->
                info.getState() == MigrationState.BASELINE && info.getVersion() != null
                && "1".equals(info.getVersion().getVersion()) && info.getType().isBaseline()
                && migrator.equals(info.getInstalledBy())
                && CentralSchemaBootstrap.DESCRIPTION.equals(info.getDescription()) && info.getChecksum() == null);
        for (var info : migrations) {
            if (info.getState().isApplied()) continue;
            if (approvedBaseline && info.getState() == MigrationState.BASELINE_IGNORED
                    && info.getVersion() != null && "1".equals(info.getVersion().getVersion())) continue;
            throw new IllegalStateException("Unverified migrations");
        }
    }
}
