package com.classchange.makeup;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.Leaning;
import com.classchange.availability.Preference;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.TravelTimes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class InstructorPreferenceScoreTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate THE_DAY = LocalDate.of(2026, 4, 20);
    private static final Duration NINETY_MINUTES = Duration.ofMinutes(90);
    private static final double PRECISELY = 1e-9;

    @Test
    void anHourTheInstructorSaidNothingAboutSitsInTheMiddle() {
        assertThat(SubScores.instructorPreference(withNothingDeclared(), at(LocalTime.of(10, 0))))
                .isCloseTo(0.6, within(PRECISELY));
    }

    @Test
    void anHourInsideAWindowTheInstructorPrefersIsWorthEverything() {
        AvailabilitySnapshot snapshot = declaring(
                window(LocalTime.of(9, 0), LocalTime.of(12, 0), Leaning.PREFERRED));

        assertThat(SubScores.instructorPreference(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void anHourInsideAWindowTheInstructorAvoidsIsWorthAlmostNothing() {
        AvailabilitySnapshot snapshot = declaring(
                window(LocalTime.of(9, 0), LocalTime.of(12, 0), Leaning.AVOID));

        assertThat(SubScores.instructorPreference(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(0.2, within(PRECISELY));
    }

    @Test
    void aSessionOnlyPartlyInsideAPreferredWindowIsNotPreferred() {
        AvailabilitySnapshot snapshot = declaring(
                window(LocalTime.of(9, 0), LocalTime.of(11, 0), Leaning.PREFERRED));

        assertThat(SubScores.instructorPreference(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(0.6, within(PRECISELY));
        assertThat(SubScores.instructorPreference(snapshot, at(LocalTime.of(9, 0))))
                .isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void aSessionOnlyPartlyInsideAnAvoidedWindowIsStillAvoided() {
        AvailabilitySnapshot snapshot = declaring(
                window(LocalTime.of(11, 0), LocalTime.of(13, 0), Leaning.AVOID));

        assertThat(SubScores.instructorPreference(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(0.2, within(PRECISELY));
    }

    @Test
    void whatIsAvoidedWinsOverWhatIsPreferredWhenTheWindowsOverlap() {
        AvailabilitySnapshot snapshot = declaring(
                window(LocalTime.of(9, 0), LocalTime.of(12, 0), Leaning.PREFERRED),
                window(LocalTime.of(10, 0), LocalTime.of(10, 30), Leaning.AVOID));

        assertThat(SubScores.instructorPreference(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(0.2, within(PRECISELY));
    }

    @Test
    void theOrderTheWindowsWereDeclaredInMakesNoDifference() {
        AvailabilitySnapshot avoidFirst = declaring(
                window(LocalTime.of(10, 0), LocalTime.of(10, 30), Leaning.AVOID),
                window(LocalTime.of(9, 0), LocalTime.of(12, 0), Leaning.PREFERRED));
        AvailabilitySnapshot preferredFirst = declaring(
                window(LocalTime.of(9, 0), LocalTime.of(12, 0), Leaning.PREFERRED),
                window(LocalTime.of(10, 0), LocalTime.of(10, 30), Leaning.AVOID));

        assertThat(SubScores.instructorPreference(avoidFirst, at(LocalTime.of(10, 0))))
                .isCloseTo(0.2, within(PRECISELY));
        assertThat(SubScores.instructorPreference(preferredFirst, at(LocalTime.of(10, 0))))
                .isCloseTo(0.2, within(PRECISELY));
    }

    @Test
    void aWindowOnAnotherDayHasNoSayAboutThisOne() {
        AvailabilitySnapshot snapshot = declaring(
                new Preference(1, SlotGrid.slotOf(LocalTime.of(9, 0)),
                        SlotGrid.slotOf(LocalTime.of(12, 0)), Leaning.AVOID));

        assertThat(SubScores.instructorPreference(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(0.6, within(PRECISELY));
    }

    @Test
    void anInstructorAlreadyOnCampusThatDayIsWorthABonus() {
        AvailabilitySnapshot free = withNothingDeclared();
        AvailabilitySnapshot alreadyThere = alreadyTeaching(
                LocalTime.of(8, 0), LocalTime.of(9, 0));

        assertThat(SubScores.instructorPreference(free, at(LocalTime.of(10, 0))))
                .isCloseTo(0.6, within(PRECISELY));
        assertThat(SubScores.instructorPreference(alreadyThere, at(LocalTime.of(10, 0))))
                .isCloseTo(0.8, within(PRECISELY));
    }

    @Test
    void theBonusCannotPushAPreferredHourAboveOne() {
        AvailabilitySnapshot snapshot = alreadyTeaching(LocalTime.of(8, 0), LocalTime.of(9, 0),
                window(LocalTime.of(9, 0), LocalTime.of(12, 0), Leaning.PREFERRED));

        assertThat(SubScores.instructorPreference(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void preferenceNeverLeavesTheUnitRangeAndTellsTheHoursApart() {
        AvailabilitySnapshot snapshot = declaring(
                window(LocalTime.of(9, 0), LocalTime.of(12, 0), Leaning.PREFERRED),
                window(LocalTime.of(14, 0), LocalTime.of(17, 0), Leaning.AVOID));
        Set<Double> seen = new LinkedHashSet<>();
        for (int slot = SlotGrid.slotOf(LocalTime.of(8, 0));
                slot <= SlotGrid.slotOf(LocalTime.of(18, 0)); slot++) {
            double score = SubScores.instructorPreference(snapshot,
                    new Candidate(THE_DAY, slot, UUID.randomUUID()));
            assertThat(score).as("slot %d", slot).isBetween(0.0, 1.0);
            seen.add(score);
        }

        assertThat(seen).containsExactlyInAnyOrder(1.0, 0.6, 0.2);
    }

    private static Candidate at(LocalTime start) {
        return new Candidate(THE_DAY, SlotGrid.slotOf(start), UUID.randomUUID());
    }

    private static Preference window(LocalTime from, LocalTime to, Leaning leaning) {
        return new Preference(0, SlotGrid.slotOf(from), SlotGrid.slotOf(to), leaning);
    }

    private static AvailabilitySnapshot withNothingDeclared() {
        return snapshot(0L, List.of());
    }

    private static AvailabilitySnapshot declaring(Preference... windows) {
        return snapshot(0L, List.of(windows));
    }

    private static AvailabilitySnapshot alreadyTeaching(LocalTime from, LocalTime to,
                                                        Preference... windows) {
        return snapshot(SlotGrid.between(from, to), List.of(windows));
    }

    private static AvailabilitySnapshot snapshot(long instructorBusy, List<Preference> windows) {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        List<LocalDate> days = new ArrayList<>(List.of(THE_DAY, THE_DAY.plusDays(1)));
        return new AvailabilitySnapshot(SOFIA, days, NINETY_MINUTES, 30, Set.of(),
                UUID.randomUUID(), THE_DAY.minusDays(7), LocalTime.of(10, 0),
                new long[] { open & ~instructorBusy, open }, new long[] { open, open },
                new long[] { SlotGrid.everyHalfHour(), SlotGrid.everyHalfHour() },
                Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), TravelTimes.assuming(20),
                windows, List.of());
    }
}
