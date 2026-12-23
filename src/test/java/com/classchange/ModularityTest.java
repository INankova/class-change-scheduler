package com.classchange;

import java.util.List;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

class ModularityTest {

    private static final ApplicationModules MODULES =
            ApplicationModules.of(Application.class, resideInAPackage("com.classchange.config.."));

    private static final JavaClasses PRODUCTION_CODE = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.classchange");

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
    void notificationReachesAnnouncementOnlyThroughItsEvents() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("com.classchange.notification..")
                .should().dependOnClassesThat()
                .resideInAPackage("com.classchange.announcement");

        rule.check(PRODUCTION_CODE);
    }

    @Test
    void writesModuleDocumentation() {
        new Documenter(MODULES).writeDocumentation();
    }
}
