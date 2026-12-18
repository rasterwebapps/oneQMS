package com.oneqms.arch;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * Build-Time Deny-by-Default Route Authorization Scanner (FR-SEC-007, AC-14).
 * Fails CI if any REST controller handler lacks an explicit @PreAuthorize rule
 * (except explicitly allow-listed unauthenticated endpoints in FR-SEC-012).
 */
class DenyByDefaultRouteScannerTest {

    private static final Set<String> ALLOWLISTED_PUBLIC_HANDLERS = Set.of(
        "com.oneqms.shared.web.HealthController#live",
        "com.oneqms.visitorportal.web.VisitorPortalController#publicVisitorStatus",
        "com.oneqms.visitorportal.web.VisitorPortalController#publicVisitorFeedback",
        "com.oneqms.visitorportal.web.VisitorPortalController#publicVisitorStream",
        "com.oneqms.visitorportal.web.VisitorPortalController#publicVisitorDelay",
        "com.oneqms.visitorportal.web.VisitorPortalController#publicVisitorLeave"
    );

    @Test
    void everyRestEndpointMustHaveExplicitAuthorizationRule() {
        JavaClasses classes = new ClassFileImporter().importPackages("com.oneqms");
        ArchRuleDefinition.methods()
            .that().areAnnotatedWith(GetMapping.class)
            .or().areAnnotatedWith(PostMapping.class)
            .or().areAnnotatedWith(PutMapping.class)
            .or().areAnnotatedWith(PatchMapping.class)
            .or().areAnnotatedWith(DeleteMapping.class)
            .or().areAnnotatedWith(RequestMapping.class)
            .should(new ArchCondition<>("declare @PreAuthorize or be explicitly allow-listed (FR-SEC-012)") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    String signature = method.getOwner().getFullName() + "#" + method.getName();
                    boolean authorized = method.isAnnotatedWith(PreAuthorize.class)
                        || method.getOwner().isAnnotatedWith(PreAuthorize.class)
                        || ALLOWLISTED_PUBLIC_HANDLERS.contains(signature);
                    if (!authorized) {
                        events.add(SimpleConditionEvent.violated(
                            method,
                            "AC-14 VIOLATION: Route " + signature + " has no explicit authorization rule!"
                        ));
                    }
                }
            })
            .check(classes);
    }
}
