package com.saaserp.erp.platform.tenancy.infrastructure;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/** Closed transactional bundle; no caller-selected paths, callbacks or nontransactional scripts. */
public final class TenantProvisioningManifest {
    public static final String DIGEST = "befc2cfa91b5a051222e9ae279ce500291d8264440785d7ff4c6ec505f61d051";
    private static final List<String> FILES = List.of("V1__tenant_resource_manifest.sql", "V2__tenant_activation_contract.sql");
    private TenantProvisioningManifest() { }
    public static void verify() {
        try {
            var resources = new PathMatchingResourcePatternResolver().getResources("classpath*:db/tenant-migration/foundation/*");
            Arrays.sort(resources, java.util.Comparator.comparing(org.springframework.core.io.Resource::getFilename));
            if (!FILES.equals(Arrays.stream(resources).map(org.springframework.core.io.Resource::getFilename).toList())) throw new IllegalStateException();
            var hash = MessageDigest.getInstance("SHA-256");
            for (var resource : resources) {
                hash.update(resource.getFilename().getBytes(StandardCharsets.UTF_8)); hash.update((byte)0);
                try (var stream = resource.getInputStream()) { hash.update(stream.readAllBytes()); } hash.update((byte)0);
            }
            if (!DIGEST.equals(HexFormat.of().formatHex(hash.digest()))) throw new IllegalStateException();
        } catch (Exception unavailable) { throw new IllegalStateException("Approved transactional tenant manifest unavailable"); }
    }
}
