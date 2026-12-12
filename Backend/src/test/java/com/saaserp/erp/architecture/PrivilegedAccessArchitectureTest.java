package com.saaserp.erp.architecture;

import architecturefixtures.ArchitectureViolations.BadController;
import architecturefixtures.ArchitectureViolations.BadEntity;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.*;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Covers annotation-based controllers as well as package-based layers. */
class PrivilegedAccessArchitectureTest {
    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("com.saaserp.erp");
    private static final ArchRule CONTROLLERS = noClasses()
            .that().areAnnotatedWith(org.springframework.web.bind.annotation.RestController.class)
            .should().dependOnClassesThat().resideInAnyPackage("..infrastructure..", "java.sql..", "javax.sql..",
                    "org.springframework.jdbc..", "org.springframework.data.redis..", "org.flywaydb..",
                    "org.postgresql..", "com.zaxxer.hikari..");
    private static final ArchRule ENTITIES = classes().that().areAnnotatedWith(jakarta.persistence.Entity.class)
            .should().resideInAPackage("..infrastructure..").allowEmptyShould(true);
    private static final ArchRule PORTS = classes().that().areInterfaces().and().haveSimpleNameEndingWith("Repository")
            .and().resideInAPackage("com.saaserp.erp..")
            .should().resideInAPackage("..application..");
    private static final ArchRule PRIVILEGED = noClasses().that().resideOutsideOfPackage("com.saaserp.erp.config..")
            .and().doNotHaveFullyQualifiedName("com.saaserp.erp.ErpApplication")
            .should().dependOnClassesThat().haveNameMatching("com\\.saaserp\\.erp\\.config\\.Central(Migrations|SchemaBootstrap)(\\$.*)?");

    @Test void controllersUseApplicationContracts() { CONTROLLERS.check(CLASSES); }
    @Test void persistenceEntitiesRemainSeparate() { ENTITIES.check(CLASSES); }
    @Test void repositoryPortsBelongToApplication() { PORTS.check(CLASSES); }
    @Test void privilegedEntrypointsAreNotBusinessDependencies() { PRIVILEGED.check(CLASSES); }
    @Test void innerLayersCannotUseJpaOrJdbcTemplates() {
        noClasses().that().resideInAnyPackage("..application..", "..domain..")
                .should().dependOnClassesThat().resideInAnyPackage("jakarta.persistence..", "org.springframework.data.jpa..",
                        "org.springframework.jdbc..", "org.flywaydb..")
                .check(CLASSES);
    }
    @Test void crossModuleDependenciesUseExplicitInnerContracts() {
        org.junit.jupiter.api.Assertions.assertEquals("com.saaserp.erp.platform.identity", module("com.saaserp.erp.platform.identity.application"));
        for (var origin : CLASSES) {
            String source = module(origin.getPackageName());
            if (source == null) continue;
            for (var dependency : origin.getDirectDependenciesFromSelf()) {
                var target = dependency.getTargetClass();
                String destination = module(target.getPackageName());
                if (destination != null && !source.equals(destination)) {
                    String boundary = target.getPackageName().substring(destination.length());
                    org.junit.jupiter.api.Assertions.assertTrue(boundary.equals(".application") || boundary.startsWith(".application.") || boundary.equals(".domain") || boundary.startsWith(".domain."),
                            () -> "Cross-module implementation dependency: " + dependency.getDescription());
                }
            }
        }
    }
    private static String module(String name) {
        var match = java.util.regex.Pattern.compile("^(com\\.saaserp\\.erp\\.(?:platform|erpcore|verticals)\\.[^.]+)(?:\\.|$)").matcher(name);
        return match.find() ? match.group(1) : null;
    }
    @Test void controllerGuardDetectsFlatPackageBypass() {
        assertThrows(AssertionError.class, () -> CONTROLLERS.check(new ClassFileImporter().importClasses(BadController.class)));
    }
    @Test void entityGuardDetectsDomainModelPersistence() {
        assertThrows(AssertionError.class, () -> ENTITIES.check(new ClassFileImporter().importClasses(BadEntity.class)));
    }
    @Test void portGuardDetectsMisplacedInterface() {
        assertThrows(AssertionError.class, () -> PORTS.check(new ClassFileImporter().importClasses(BadRepository.class)));
    }
    @Test void privilegedGuardDetectsMigrationInvocation() {
        assertThrows(AssertionError.class, () -> PRIVILEGED.check(new ClassFileImporter().importClasses(BadWorker.class)));
    }
    interface BadRepository { }
    static class BadWorker { void invoke() throws Exception { com.saaserp.erp.config.CentralMigrations.manifest("platform"); } }
}
