package com.saaserp.erp.config;

import java.sql.DriverManager;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Trusted privileged harness. All denial probes connect using actual runtime credentials. */
class ExecutionBoundaryIntegrationTest {
    private String url() {
        return "jdbc:postgresql://" + System.getenv("TEST_DB_HOST") + ":"
                + System.getenv("TEST_DB_PORT") + "/hich_erp_test";
    }

    @Test
    void runtimeCanOnlyReadBooleanCompatibilityAndCannotAssumePrivilegedRoles() throws Exception {
        try (var c = DriverManager.getConnection(url(), System.getenv("TEST_DB_RUNTIME_USER"),
                System.getenv("TEST_DB_RUNTIME_PASSWORD"))) {
            for (String schema : new String[]{"platform", "billing"}) {
                try (var q = c.prepareStatement("SELECT " + schema + ".runtime_schema_compatible(?)")) {
                    q.setString(1, CentralMigrations.manifest(schema));
                    try (var rows = q.executeQuery()) { rows.next(); assertThat(rows.getBoolean(1)).isTrue(); }
                    q.setString(1, "0".repeat(64));
                    try (var rows = q.executeQuery()) { rows.next(); assertThat(rows.getBoolean(1)).isFalse(); }
                }
                for (String sql : new String[]{"SELECT * FROM " + schema + ".flyway_schema_history",
                        "INSERT INTO " + schema + ".runtime_compatibility VALUES(true,'" + "0".repeat(64) + "','x')",
                        "DELETE FROM " + schema + ".runtime_compatibility",
                        "SELECT " + schema + ".central_history_fingerprint()"}) {
                    try (var statement = c.createStatement()) {
                        assertThat(assertThrows(SQLException.class, () -> statement.execute(sql)).getSQLState())
                                .isEqualTo("42501");
                    }
                }
            }
            for (String role : new String[]{"hich_migrator_dev", "hich_migrator_test", "hich_provisioner"}) {
                try (var q = c.createStatement()) {
                    assertThat(assertThrows(SQLException.class, () -> q.execute("SET ROLE " + role)).getSQLState())
                            .isEqualTo("42501");
                }
            }
        }
    }

    @Test
    void missingOrTamperedEvidenceIsRejectedAndRollbackRestoresIt() throws Exception {
        try (var c = DriverManager.getConnection(url(), System.getenv("TEST_DB_MIGRATION_USER"),
                System.getenv("TEST_DB_MIGRATION_PASSWORD"))) {
            c.setAutoCommit(false);
            try {
                for (String schema : new String[]{"platform", "billing"}) {
                    try (var q = c.createStatement()) {
                        q.executeUpdate("UPDATE " + schema + ".runtime_compatibility SET history='invalid'");
                    }
                    assertRejected(c, schema);
                    try (var q = c.createStatement()) { q.executeUpdate("DELETE FROM " + schema + ".runtime_compatibility"); }
                    assertRejected(c, schema);
                }
            } finally { c.rollback(); }
        }
    }

    @Test
    void startupCompatibilityGateRejectsMissingAndIncompatibleEvidence() throws Exception {
        var runtime = new org.springframework.jdbc.datasource.DriverManagerDataSource(url(),
                System.getenv("TEST_DB_RUNTIME_USER"), System.getenv("TEST_DB_RUNTIME_PASSWORD"));
        var gate = new SchemaCompatibilityConfig();
        assertThat(gate.centralSchemaCompatibility(runtime)).isNotNull();
        try (var c = DriverManager.getConnection(url(), System.getenv("TEST_DB_MIGRATION_USER"),
                System.getenv("TEST_DB_MIGRATION_PASSWORD"))) {
            String manifest;
            String history;
            try (var q = c.createStatement(); var rows = q.executeQuery(
                    "SELECT manifest,history FROM platform.runtime_compatibility WHERE singleton")) {
                rows.next(); manifest = rows.getString(1); history = rows.getString(2);
            }
            try {
                try (var q = c.createStatement()) {
                    q.executeUpdate("UPDATE platform.runtime_compatibility SET manifest='" + "0".repeat(64) + "'");
                }
                assertThat(assertThrows(IllegalStateException.class,
                        () -> gate.centralSchemaCompatibility(runtime)).getMessage())
                        .isEqualTo("Central schema compatibility rejected");
                try (var q = c.createStatement()) { q.executeUpdate("DELETE FROM platform.runtime_compatibility"); }
                assertThrows(IllegalStateException.class, () -> gate.centralSchemaCompatibility(runtime));
            } finally {
                try (var q = c.prepareStatement("INSERT INTO platform.runtime_compatibility VALUES(true,?,?) "
                        + "ON CONFLICT(singleton) DO UPDATE SET manifest=EXCLUDED.manifest,history=EXCLUDED.history")) {
                    q.setString(1, manifest); q.setString(2, history); q.executeUpdate();
                }
            }
        }
        assertThat(gate.centralSchemaCompatibility(runtime)).isNotNull();
    }

    @Test
    void failedMigrationCannotPublishCompatibility(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory)
            throws Exception {
        var resource = directory.resolve("db/migration/platform/V999__stage02b_failure_probe.sql");
        java.nio.file.Files.createDirectories(resource.getParent());
        java.nio.file.Files.writeString(resource, "SELECT 1/0;");
        var thread = Thread.currentThread();
        var original = thread.getContextClassLoader();
        try (var loader = new java.net.URLClassLoader(new java.net.URL[]{directory.toUri().toURL()}, original)) {
            thread.setContextClassLoader(loader);
            assertThrows(Exception.class, () -> CentralMigrations.run("hich_erp_test", System.getenv()));
        } finally {
            thread.setContextClassLoader(original);
        }
        try (var c = DriverManager.getConnection(url(), System.getenv("TEST_DB_RUNTIME_USER"),
                System.getenv("TEST_DB_RUNTIME_PASSWORD"))) {
            assertRejected(c, "platform");
            assertRejected(c, "billing");
        } finally {
            // The failed transactional probe leaves no successful migration; normal validation
            // must succeed without repair/history changes, then restore both attestations.
            CentralMigrations.run("hich_erp_test", System.getenv());
        }
    }

    private void assertRejected(java.sql.Connection c, String schema) throws Exception {
        try (var q = c.prepareStatement("SELECT " + schema + ".runtime_schema_compatible(?)")) {
            q.setString(1, CentralMigrations.manifest(schema));
            try (var rows = q.executeQuery()) { rows.next(); assertThat(rows.getBoolean(1)).isFalse(); }
        }
    }
}
