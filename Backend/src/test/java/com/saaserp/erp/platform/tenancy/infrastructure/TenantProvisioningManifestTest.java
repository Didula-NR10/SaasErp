package com.saaserp.erp.platform.tenancy.infrastructure;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TenantProvisioningManifestTest {
    @Test void independentlyPinsTheApprovedTransactionalBundle(){
        assertEquals("befc2cfa91b5a051222e9ae279ce500291d8264440785d7ff4c6ec505f61d051",TenantProvisioningManifest.DIGEST);TenantProvisioningManifest.verify();
    }
    @Test void neverPermitsACallerSelectedMigrationRoot(){
        var methods=java.util.Arrays.stream(TenantProvisioningManifest.class.getDeclaredMethods()).filter(method -> java.lang.reflect.Modifier.isPublic(method.getModifiers())).toList();
        assertEquals(1,methods.size());assertEquals(0,methods.getFirst().getParameterCount());
    }
    @Test void unexpectedClasspathMigrationOrConfigurationRejectsBeforeExecution() throws Exception {
        var root=java.nio.file.Files.createTempDirectory("phase07-manifest-negative-");
        var folder=root.resolve("db/tenant-migration/foundation");java.nio.file.Files.createDirectories(folder);
        var previous=Thread.currentThread().getContextClassLoader();
        try(var extra=new java.net.URLClassLoader(new java.net.URL[]{root.toUri().toURL()},previous)){
            java.nio.file.Files.writeString(folder.resolve("V999__unapproved.sql"),"SELECT 1;");Thread.currentThread().setContextClassLoader(extra);
            assertThrows(IllegalStateException.class,TenantProvisioningManifest::verify);
        } finally {
            Thread.currentThread().setContextClassLoader(previous);
            try(var paths=java.nio.file.Files.walk(root)){for(var path:paths.sorted(java.util.Comparator.reverseOrder()).toList())java.nio.file.Files.delete(path);}
        }
    }
}
