package com.saaserp.erp.platform.tenancy.infrastructure;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.saaserp.erp.platform.tenancy.application.TenantInitializationRepository;

class TenantMigrationManifestTest {
    @Test void approvedProductsShareOneExactNonRecursiveFoundationManifest() {
        TenantMigrationManifest.verify();
        for(String product:List.of("mobile_shop","salon")) assertEquals(List.of("classpath:db/tenant-migration/foundation"),TenantMigrationManifest.locations(product,1));
        assertEquals("7d80baded653c7e1a15fc58c252f73733fd74d81fadeb65de87a1551a94472fd",TenantMigrationManifest.SHA256);
    }
    @Test void unknownProductsVersionsAndPathInjectionReject() {
        for(String product:Arrays.asList(null,"","../foundation","classpath:db/migration","mobile_shop/**","other"))
            assertThrows(IllegalArgumentException.class,()->TenantMigrationManifest.locations(product,1));
        for(int version:new int[]{-1,0,2,Integer.MAX_VALUE}) assertThrows(IllegalArgumentException.class,()->TenantMigrationManifest.locations("mobile_shop",version));
    }
    @Test void issuerPortAcceptsNoTenantSchemaSqlPathOrPermissionParameters() {
        var methods=TenantInitializationRepository.class.getDeclaredMethods();assertEquals(2,methods.length);
        for(var method:methods)assertArrayEquals(new Class<?>[]{java.util.UUID.class,java.util.UUID.class,java.util.UUID.class},method.getParameterTypes());
        assertThrows(IllegalArgumentException.class,()->new JdbcTenantInitializationRepository(new org.springframework.jdbc.datasource.DriverManagerDataSource()));
    }
}
