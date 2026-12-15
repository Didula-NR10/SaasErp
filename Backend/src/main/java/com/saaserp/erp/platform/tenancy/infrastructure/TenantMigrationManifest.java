package com.saaserp.erp.platform.tenancy.infrastructure;

import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

/** Closed, non-recursive manifest. This validates resources; it never executes tenant Flyway. */
public final class TenantMigrationManifest {
    public static final String LOCATION = "classpath:db/tenant-migration/foundation";
    public static final String SHA256 = "7d80baded653c7e1a15fc58c252f73733fd74d81fadeb65de87a1551a94472fd";
    private static final String FILE = "db/tenant-migration/foundation/V1__tenant_resource_manifest.sql";
    private TenantMigrationManifest() { }
    public static List<String> locations(String product, int version) {
        if (product == null || !List.of("mobile_shop", "salon").contains(product) || version != 1) {
            throw new IllegalArgumentException("Unapproved tenant migration manifest");
        }
        return List.of(LOCATION);
    }
    public static void verify() {
        try (var stream = TenantMigrationManifest.class.getClassLoader().getResourceAsStream(FILE)) {
            if (stream == null || !SHA256.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(stream.readAllBytes())))) {
                throw new IllegalStateException("Tenant migration manifest integrity rejected");
            }
        } catch (java.io.IOException | java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("Tenant migration manifest unavailable");
        }
    }
}
