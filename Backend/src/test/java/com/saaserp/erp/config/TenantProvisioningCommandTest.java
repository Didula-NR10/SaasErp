package com.saaserp.erp.config;

import java.nio.file.Path;
import java.util.*;
import com.zaxxer.hikari.*;
import com.saaserp.erp.platform.tenancy.infrastructure.JdbcTenantProvisioningStore;
import com.saaserp.erp.shared.tenant.infrastructure.credential.FileCredentialMaterial;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TenantProvisioningCommandTest {
    private static final Path CONFIGURATION=Path.of("/private/test-worker.properties");
    private static Map<String,String> values() {
        var values=new HashMap<String,String>();values.put("database","hich_erp_test");values.put("host","localhost");values.put("port","5432");
        values.put("jdbcUrl","jdbc:postgresql://localhost:5432/hich_erp_test?sslmode=verify-full");
        values.put("runtimeKeys","/private/runtime.properties");values.put("migrationKeys","/private/migration.properties");values.put("caFile","/private/ca.crt");
        values.put("consumerPassword",UUID.randomUUID().toString());values.put("issuerPassword",UUID.randomUUID().toString());return values;
    }
    @Test void onceBuildsPurposeSeparatedBoundedSourcesAndClosesAllAuthorities() throws Exception {
        var values=values();var configs=new ArrayList<HikariConfig>();
        try(var material=mockStatic(FileCredentialMaterial.class);var files=mockConstruction(FileCredentialMaterial.class);
            var sources=mockConstruction(HikariDataSource.class,(mock,context)->configs.add((HikariConfig)context.arguments().getFirst()));
            var stores=mockConstruction(JdbcTenantProvisioningStore.class,(mock,context)->when(mock.claim()).thenReturn(Optional.empty()))) {
            material.when(FileCredentialMaterial::effectiveUid).thenReturn(10003L);
            material.when(()->FileCredentialMaterial.readPrivateProperties(CONFIGURATION)).thenReturn(values);
            TenantProvisioningCommand.execute(new String[]{"--once"},CONFIGURATION,milliseconds->{throw new AssertionError("Once must never wait");});
            material.verify(()->FileCredentialMaterial.requireExecutionUid(10003));
            assertEquals(2,files.constructed().size());assertEquals(2,configs.size());assertEquals(1,stores.constructed().size());
            assertEquals("hich_provisioner_test",configs.get(0).getUsername());assertEquals("hich_issuer_test",configs.get(1).getUsername());
            for(var config:configs){assertEquals(1,config.getMaximumPoolSize());assertEquals(0,config.getMinimumIdle());assertEquals(1000,config.getConnectionTimeout());}
            assertNull(configs.get(0).getConnectionInitSql());assertEquals(JdbcTenantProvisioningStore.ISSUER_INIT,configs.get(1).getConnectionInitSql());
            for(var source:sources.constructed())verify(source).close();verify(stores.constructed().getFirst()).close();
        }
    }
    @Test void rejectsUidArgumentsAndUntrustedTlsConfigurationBeforeOpeningAnyPool() throws Exception {
        try(var material=mockStatic(FileCredentialMaterial.class);var sources=mockConstruction(HikariDataSource.class)) {
            var values=values();material.when(()->FileCredentialMaterial.readPrivateProperties(CONFIGURATION)).thenReturn(values);
            for(String[] args:new String[][]{new String[0],new String[]{"--repair"},new String[]{"--once","--loop"}})
                assertThrows(IllegalStateException.class,()->TenantProvisioningCommand.execute(args,CONFIGURATION,m->{}));
            assertThrows(IllegalStateException.class,()->TenantProvisioningCommand.execute(new String[]{"--once"},CONFIGURATION,m->{}));
            material.when(FileCredentialMaterial::effectiveUid).thenReturn(10003L);
            for(String url:new String[]{"not-jdbc","jdbc:postgresql://localhost/hich_erp_test?sslmode=disable","jdbc:postgresql://localhost/hich_erp_test?sslmode=verify-full&sslfactory=untrusted","jdbc:postgresql://localhost/hich_erp_test?sslmode=verify-full&sslhostnameverifier=untrusted","jdbc:postgresql://localhost/hich_erp_test?sslmode=verify-full&user=other","jdbc:postgresql://localhost/hich_erp_test?sslmode=verify-full&password=untrusted","jdbc:postgresql://elsewhere/hich_erp_test?sslmode=verify-full","jdbc:postgresql://localhost:5433/hich_erp_test?sslmode=verify-full","jdbc:postgresql://localhost/other?sslmode=verify-full"}) {
                values.put("jdbcUrl",url);assertThrows(IllegalStateException.class,()->TenantProvisioningCommand.execute(new String[]{"--once"},CONFIGURATION,m->{}));
            }
            assertTrue(sources.constructed().isEmpty());
        }
    }
    @Test void blockedOnceFailsAndLoopBackoffInterruptionPropagatesForMainToRestore() throws Exception {
        for(boolean loop:new boolean[]{false,true}) {
            try(var material=mockStatic(FileCredentialMaterial.class);var files=mockConstruction(FileCredentialMaterial.class);
                var sources=mockConstruction(HikariDataSource.class);var stores=mockConstruction(JdbcTenantProvisioningStore.class,(mock,context)->when(mock.claim()).thenThrow(new IllegalStateException("synthetic unavailable")))) {
                material.when(FileCredentialMaterial::effectiveUid).thenReturn(10003L);material.when(()->FileCredentialMaterial.readPrivateProperties(CONFIGURATION)).thenReturn(values());
                if(loop)assertThrows(InterruptedException.class,()->TenantProvisioningCommand.execute(new String[]{"--loop"},CONFIGURATION,m->{throw new InterruptedException();}));
                else assertThrows(IllegalStateException.class,()->TenantProvisioningCommand.execute(new String[]{"--once"},CONFIGURATION,m->{throw new AssertionError();}));
                for(var source:sources.constructed())verify(source).close();verify(stores.constructed().getFirst()).close();
            }
        }
    }
    @Test void idleLoopRestoresInterruptionAndClosesSources() throws Exception {
        try(var material=mockStatic(FileCredentialMaterial.class);var files=mockConstruction(FileCredentialMaterial.class);var sources=mockConstruction(HikariDataSource.class);
            var stores=mockConstruction(JdbcTenantProvisioningStore.class,(mock,context)->when(mock.claim()).thenReturn(Optional.empty()))) {
            material.when(FileCredentialMaterial::effectiveUid).thenReturn(10003L);material.when(()->FileCredentialMaterial.readPrivateProperties(CONFIGURATION)).thenReturn(values());
            try {
                TenantProvisioningCommand.execute(new String[]{"--loop"},CONFIGURATION,m->{throw new InterruptedException();});
                assertTrue(Thread.currentThread().isInterrupted());
                for(var source:sources.constructed())verify(source).close();verify(stores.constructed().getFirst()).close();
            }finally{Thread.interrupted();}
        }
    }
    @Test void malformedConfigurationAndPurposeSharedMaterialNeverOpenServicePools() throws Exception {
        for(String field:new String[]{"missing","extra","database","host","port-low","port-high","same-material","short-password","long-password","null-password"}){
            var values=values();if(field.equals("missing"))values.remove("caFile");if(field.equals("extra"))values.put("unreviewed","value");if(field.equals("database"))values.put("database","unapproved");if(field.equals("host"))values.put("host","localhost;command");if(field.equals("port-low"))values.put("port","0");if(field.equals("port-high"))values.put("port","65536");
            if(field.equals("short-password"))values.put("consumerPassword","short");if(field.equals("long-password"))values.put("consumerPassword","x".repeat(1025));if(field.equals("null-password"))values.put("consumerPassword",null);
            try(var material=mockStatic(FileCredentialMaterial.class);var files=mockConstruction(FileCredentialMaterial.class,(file,context)->when(file.sharesMaterial(any())).thenReturn(field.equals("same-material")));var sources=mockConstruction(HikariDataSource.class)){
                material.when(FileCredentialMaterial::effectiveUid).thenReturn(10003L);material.when(()->FileCredentialMaterial.readPrivateProperties(CONFIGURATION)).thenReturn(values);
                assertThrows(IllegalStateException.class,()->TenantProvisioningCommand.execute(new String[]{"--once"},CONFIGURATION,m->{}));assertTrue(sources.constructed().isEmpty());
            }
        }
    }

}
