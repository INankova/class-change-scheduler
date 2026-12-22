package com.classchange;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static org.assertj.core.api.Assertions.assertThat;

class ModularityTest {

    private static final ApplicationModules MODULES =
            ApplicationModules.of(Application.class, resideInAPackage("com.classchange.config.."));

    private static final List<String> EXPECTED_MODULES = List.of(
            "identity",
            "scheduling",
            "availability",
            "makeup",
            "announcement",
            "notification",
            "web");

    @Test
    void everyModuleFromTheDesignExists() {
        assertThat(MODULES.stream().map(ApplicationModule::getIdentifier).map(Object::toString))
                .containsExactlyInAnyOrderElementsOf(EXPECTED_MODULES);
    }

    @Test
    void declaredDependenciesMatchActualImports() {
        MODULES.verify();
    }

    @Test
    void notificationNeverReachesIntoAnnouncement() {
        ApplicationModule notification = MODULES.getModuleByName("notification").orElseThrow();

        assertThat(notification.getAllDependencies(MODULES).containsModuleNamed("announcement")).isFalse();
    }

    @Test
    void writesModuleDocumentation() {
        new Documenter(MODULES).writeDocumentation();
    }
}
