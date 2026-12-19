package com.oneqms.arch;

import com.oneqms.OneQmsApplication;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModularityAndHexagonalArchTest {

    @Test
    void verifySpringModulithBoundaries() {
        ApplicationModules.of(OneQmsApplication.class).verify();
    }

    @Test
    void domainModulesMustNotDependOnWebControllers() {
        JavaClasses classes = new ClassFileImporter().importPackages("com.oneqms");
        ArchRuleDefinition.noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAPackage("..web..")
            .allowEmptyShould(true)
            .check(classes);
    }

    @Test
    void coreDomainsMustNotDependOnAdapterImplementations() {
        JavaClasses classes = new ClassFileImporter().importPackages("com.oneqms");
        ArchRuleDefinition.noClasses()
            .that().resideInAnyPackage("com.oneqms.tokenengine..", "com.oneqms.routingpolicy..", "com.oneqms.tenantconfig..")
            .should().dependOnClassesThat().resideInAnyPackage(
                "com.oneqms.storage.internal..",
                "com.oneqms.audiotts.internal..",
                "com.oneqms.notification.internal.."
            )
            .allowEmptyShould(true)
            .check(classes);
    }
}
