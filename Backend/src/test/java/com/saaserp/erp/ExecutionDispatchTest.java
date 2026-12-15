package com.saaserp.erp;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import com.saaserp.erp.config.CentralMigrations;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExecutionDispatchTest {
    @Test void webLaunchHasNoPrivilegedExecutionAndUsesOnlyTheFixedApplication() throws Exception {
        try(var application=mockStatic(SpringApplication.class);var migration=mockStatic(CentralMigrations.class)) {
            ErpApplication.dispatch(new String[0],Map.of("HICH_EXECUTION_MODE","web"));
            application.verify(()->SpringApplication.run(ErpApplication.class));
            migration.verifyNoInteractions();
        }
    }
    @Test void webRejectsEveryPrivilegedCredentialFamilyBeforeStarting() {
        try(var application=mockStatic(SpringApplication.class);var migration=mockStatic(CentralMigrations.class)) {
            for(String name:new String[]{"DB_MIGRATION_USER","TEST_DB_MIGRATION_PASSWORD","PROVISIONER_CONFIG","PGPASSWORD","REDIS_PASSWORD","REDIS_CONTROL_DIRECTORY","HICH_REDIS_CONTAINER"}) {
                assertThrows(IllegalArgumentException.class,()->ErpApplication.dispatch(new String[0],Map.of("HICH_EXECUTION_MODE","web",name,"untrusted")));
            }
            application.verifyNoInteractions();migration.verifyNoInteractions();
        }
    }
    @Test void onlyExplicitCentralMigrationDispatchReceivesTheOriginalEnvironment() throws Exception {
        var environment=Map.of("HICH_EXECUTION_MODE","central-migrate","MIGRATION_DATABASE","hich_erp_test");
        try(var application=mockStatic(SpringApplication.class);var migration=mockStatic(CentralMigrations.class)) {
            ErpApplication.dispatch(new String[0],environment);
            migration.verify(()->CentralMigrations.run("hich_erp_test",environment));
            application.verifyNoInteractions();
        }
    }
    @Test void missingUnknownProvisionAndArgumentOverridesNeverStartEitherAuthority() {
        try(var application=mockStatic(SpringApplication.class);var migration=mockStatic(CentralMigrations.class)) {
            for(Map<String,String> environment:java.util.List.of(Map.<String,String>of(),Map.of("HICH_EXECUTION_MODE",""),Map.of("HICH_EXECUTION_MODE"," "),Map.of("HICH_EXECUTION_MODE","unknown")))
                assertThrows(IllegalArgumentException.class,()->ErpApplication.dispatch(new String[0],environment));
            assertThrows(IllegalStateException.class,()->ErpApplication.dispatch(new String[0],Map.of("HICH_EXECUTION_MODE","provision")));
            for(String mode:new String[]{"web","central-migrate","provision"})
                assertThrows(IllegalArgumentException.class,()->ErpApplication.dispatch(new String[]{"--override"},Map.of("HICH_EXECUTION_MODE",mode)));
            application.verifyNoInteractions();migration.verifyNoInteractions();
        }
    }
    @Test void migrationFailurePropagatesWithoutFallingBackToWeb() {
        var environment=Map.of("HICH_EXECUTION_MODE","central-migrate","MIGRATION_DATABASE","hich_erp_test");
        try(var application=mockStatic(SpringApplication.class);var migration=mockStatic(CentralMigrations.class)) {
            migration.when(()->CentralMigrations.run("hich_erp_test",environment)).thenThrow(new IllegalStateException("synthetic migration failure"));
            assertThrows(IllegalStateException.class,()->ErpApplication.dispatch(new String[0],environment));
            application.verifyNoInteractions();
        }
    }
}
