package com.classchange.architecture;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.TimeZone;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

class TimeArchitectureTest {

    private static final JavaClasses PRODUCTION_CODE = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.classchange");

    @Test
    void theAlgorithmReadsNothingButTheSnapshotItWasGiven() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("com.classchange.makeup")
                .should().dependOnClassesThat()
                .haveNameMatching(".*(Repository|JdbcClient|JdbcTemplate|EntityManager"
                        + "|DataSource)")
                .orShould().dependOnClassesThat()
                .resideInAPackage("com.classchange.makeup.policy..")
                .orShould().dependOnClassesThat()
                .resideInAPackage("com.classchange.makeup.proposal..")
                .because("design.md 3 makes the algorithm a pure function of the snapshot, "
                        + "which is what lets a ranking be reproduced and explained; the only "
                        + "packages that may read a database are makeup.policy and "
                        + "makeup.proposal, and nothing in the scoring package may reach "
                        + "into either");

        rule.allowEmptyShould(true).check(PRODUCTION_CODE);
    }

    @Test
    void nothingInTheAlgorithmReadsTheClockOrRollsADie() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("com.classchange.makeup..")
                .should().dependOnClassesThat().haveNameMatching(".*(Random|Clock)")
                .because("a ranking that depends on when it was asked for, or on chance, "
                        + "cannot be reproduced or explained afterwards");

        rule.allowEmptyShould(true).check(PRODUCTION_CODE);
    }

    @Test
    void timeArrivesOnlyThroughTheInjectedClock() {
        ArchRule rule = noClasses()
                .that().resideOutsideOfPackage("com.classchange.config..")
                .should().callMethod(Instant.class, "now")
                .orShould().callMethod(LocalDate.class, "now")
                .orShould().callMethod(LocalDateTime.class, "now")
                .orShould().callMethod(LocalTime.class, "now")
                .orShould().callMethod(ZonedDateTime.class, "now")
                .orShould().callMethod(OffsetDateTime.class, "now")
                .orShould().callMethod(System.class, "currentTimeMillis")
                .orShould().callMethod(System.class, "nanoTime")
                .orShould().callMethod(Clock.class, "systemUTC")
                .orShould().callMethod(Clock.class, "systemDefaultZone")
                .orShould().callMethod(ZoneId.class, "systemDefault")
                .orShould().callMethod(TimeZone.class, "getDefault")
                .because("a fixed Clock in tests is the only thing that makes golden-master "
                        + "and determinism assertions meaningful");

        rule.check(PRODUCTION_CODE);
    }
}
