package com.saaserp.erp.platform.billing.infrastructure.payhere;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

class PayHereBoundaryTest {
    @Test void checksumHasNoPersistenceOrFinancialMutationDependency() {
        var classes = new ClassFileImporter().importClasses(PayHereChecksum.class, PayHereStatus.class);
        noClasses().should().dependOnClassesThat().haveSimpleNameEndingWith("Repository").check(classes);
        noClasses().should().dependOnClassesThat().resideInAnyPackage(
            "java.sql..", "javax.sql..", "org.springframework.jdbc..", "org.springframework.transaction..",
            "..platform.identity..", "..platform.notifications..", "..shared.tenant..",
            "org.springframework.context..", "java.net.http..").check(classes);
    }
}
