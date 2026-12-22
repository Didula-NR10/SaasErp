package com.saaserp.erp.architecture;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

class ErpCoreArchitectureTest {
    private final com.tngtech.archunit.core.domain.JavaClasses classes=new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("com.saaserp.erp");
    @Test void tenantExecutionPortAndCallersCannotExposeJdbcOrOuterImplementation() {
        noClasses().that().resideInAPackage("com.saaserp.erp.shared.tenant.application..")
                .should().dependOnClassesThat().resideInAnyPackage("java.sql..","javax.sql..","org.springframework..","..infrastructure..","..platform..")
                .check(classes);
        noClasses().that().resideInAnyPackage("..api..","..application..","..domain..")
                .should().dependOnClassesThat().haveFullyQualifiedName("com.saaserp.erp.shared.tenant.infrastructure.persistence.JdbcTenantTransaction")
                .check(classes);
    }
    @Test void erpAdaptersCannotAcquireAnIndependentConnection() {
        noClasses().that().resideInAPackage("com.saaserp.erp.erpcore..")
                .should().dependOnClassesThat().resideInAnyPackage("javax.sql..","com.zaxxer.hikari..","org.springframework.jdbc.core..")
                .allowEmptyShould(true).check(classes);
        noClasses().that().resideInAPackage("com.saaserp.erp.erpcore..")
                .should().dependOnClassesThat().haveFullyQualifiedName("java.sql.DriverManager")
                .allowEmptyShould(true).check(classes);
    }
}
