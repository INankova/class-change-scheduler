package com.classchange.makeup;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.TravelTimes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SubScoresTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate ORIGINAL = LocalDate.of(2026, 4, 13);
    private static final LocalDate THE_DAY = LocalDate.of(2026, 4, 20);
    private static final Duration NINETY_MINUTES = Duration.ofMinutes(90);
    private static final double PRECISELY = 1e-9;
    private static final double COMFORT = 6.0;
    private static final TravelTimes NO_TRAVEL = TravelTimes.assuming(20);

    @Test
    void theOriginalDateItselfLosesNothingToTime() {
        assertThat(SubScores.recency(ORIGINAL, ORIGINAL)).isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void aWeekAfterTheOriginalIsWorthHalf() {
        assertThat(SubScores.recency(ORIGINAL.plusDays(7), ORIGINAL))
                .isCloseTo(0.5, within(PRECISELY));
    }

    @Test
    void afterAFortnightOnlyAQuarterIsLeft() {
        assertThat(SubScores.recency(ORIGINAL.plusDays(14), ORIGINAL))
                .isCloseTo(0.25, within(PRECISELY));
    }

    @Test
    void everyDayFurtherAwayIsWorthLessThanTheOneBeforeIt() {
        double previous = Double.MAX_VALUE;
        for (int day = 0; day <= 40; day++) {
            double score = SubScores.recency(ORIGINAL.plusDays(day), ORIGINAL);
            assertThat(score).as("day %d after", day).isLessThan(previous);
            previous = score;
        }
    }

    @Test
    void movingAMakeUpEarlierCostsATenthThatTheSameDistanceLaterDoesNot() {
        assertThat(SubScores.recency(ORIGINAL.plusDays(7), ORIGINAL))
                .isCloseTo(0.5, within(PRECISELY));
        assertThat(SubScores.recency(ORIGINAL.minusDays(7), ORIGINAL))
                .isCloseTo(0.45, within(PRECISELY));
    }

    @Test
    void theDayBeforeTheOriginalIsStillDockedTheTenth() {
        double before = SubScores.recency(ORIGINAL.minusDays(1), ORIGINAL);
        double after = SubScores.recency(ORIGINAL.plusDays(1), ORIGINAL);

        assertThat(before).isLessThan(after);
        assertThat(before).isCloseTo(after * 0.9, within(PRECISELY));
    }

    @Test
    void recencyNeverLeavesTheUnitRangeAndNeverSitsStill() {
        Set<Double> seen = new LinkedHashSet<>();
        for (int day = -60; day <= 60; day++) {
            double score = SubScores.recency(ORIGINAL.plusDays(day), ORIGINAL);
            assertThat(score).as("day %d", day).isBetween(0.0, 1.0);
            seen.add(score);
        }

        assertThat(seen).hasSizeGreaterThan(100);
        assertThat(seen).anySatisfy(score -> assertThat(score).isGreaterThan(0.9));
    }

    @Test
    void aSlotButtedAgainstAnExistingSessionCostsTheGroupNothing() {
        AvailabilitySnapshot snapshot = oneDay(busy(LocalTime.of(8, 0), LocalTime.of(10, 0)), 30);

        assertThat(SubScores.adjacency(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void aQuarterOfAnHourAfterASessionIsStillTheSameTrip() {
        AvailabilitySnapshot snapshot = oneDay(busy(LocalTime.of(8, 0), LocalTime.of(10, 0)), 30);

        assertThat(SubScores.adjacency(snapshot, at(LocalTime.of(10, 15))))
                .isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void aGapOfUpToAnHourIsWorthEightTenths() {
        AvailabilitySnapshot snapshot = oneDay(busy(LocalTime.of(8, 0), LocalTime.of(10, 0)), 30);

        assertThat(SubScores.adjacency(snapshot, at(LocalTime.of(10, 30))))
                .isCloseTo(0.8, within(PRECISELY));
        assertThat(SubScores.adjacency(snapshot, at(LocalTime.of(11, 0))))
                .isCloseTo(0.8, within(PRECISELY));
    }

    @Test
    void aLongerWaitOnADayAlreadySpentOnCampusIsWorthHalf() {
        AvailabilitySnapshot snapshot = oneDay(busy(LocalTime.of(8, 0), LocalTime.of(10, 0)), 30);

        assertThat(SubScores.adjacency(snapshot, at(LocalTime.of(11, 15))))
                .isCloseTo(0.5, within(PRECISELY));
    }

    @Test
    void aDayWithNothingElseOnItMeansATripMadeForThisAlone() {
        AvailabilitySnapshot snapshot = oneDay(0L, 30);

        assertThat(SubScores.adjacency(snapshot, at(LocalTime.of(11, 0))))
                .isCloseTo(0.15, within(PRECISELY));
    }

    @Test
    void theGapIsMeasuredToWhicheverSessionIsNearer() {
        long early = busy(LocalTime.of(8, 0), LocalTime.of(9, 0));
        long late = busy(LocalTime.of(14, 0), LocalTime.of(15, 0));
        AvailabilitySnapshot snapshot = oneDay(early | late, 30);

        assertThat(SubScores.adjacency(snapshot, at(LocalTime.of(12, 0))))
                .isCloseTo(0.8, within(PRECISELY));
    }

    @Test
    void theBiggerCohortDecidesWhatTheSlotIsWorth() {
        UUID crowd = UUID.randomUUID();
        UUID few = UUID.randomUUID();
        Map<UUID, Long> busy = new LinkedHashMap<>();
        busy.put(crowd, busy(LocalTime.of(8, 0), LocalTime.of(10, 0)));
        busy.put(few, 0L);
        Map<UUID, Integer> sizes = new LinkedHashMap<>();
        sizes.put(crowd, 200);
        sizes.put(few, 20);

        double weighted = SubScores.adjacency(groups(busy, sizes), at(LocalTime.of(10, 0)));

        assertThat(weighted).isCloseTo((200 * 1.0 + 20 * 0.15) / 220, within(PRECISELY));
        assertThat(weighted).isNotCloseTo((1.0 + 0.15) / 2, within(0.01));
    }

    @Test
    void groupsThatNobodyIsEnrolledInFallBackToAPlainMean() {
        UUID one = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        Map<UUID, Long> busy = new LinkedHashMap<>();
        busy.put(one, busy(LocalTime.of(8, 0), LocalTime.of(10, 0)));
        busy.put(other, 0L);
        Map<UUID, Integer> sizes = new LinkedHashMap<>();
        sizes.put(one, 0);
        sizes.put(other, 0);

        assertThat(SubScores.adjacency(groups(busy, sizes), at(LocalTime.of(10, 0))))
                .isCloseTo((1.0 + 0.15) / 2, within(PRECISELY));
    }

    @Test
    void withNoGroupAtAllThereIsNobodyLeftToInconvenience() {
        AvailabilitySnapshot snapshot = groups(Map.of(), Map.of());

        assertThat(SubScores.adjacency(snapshot, at(LocalTime.of(11, 0))))
                .isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void adjacencyNeverLeavesTheUnitRangeAndTellsTheSlotsApart() {
        AvailabilitySnapshot snapshot = oneDay(busy(LocalTime.of(9, 0), LocalTime.of(11, 0)), 30);
        Set<Double> seen = new LinkedHashSet<>();
        for (int slot = SlotGrid.slotOf(LocalTime.of(8, 0));
                slot <= SlotGrid.slotOf(LocalTime.of(18, 0)); slot++) {
            double score = SubScores.adjacency(snapshot,
                    new Candidate(THE_DAY, slot, UUID.randomUUID()));
            assertThat(score).as("slot %d", slot).isBetween(0.0, 1.0);
            seen.add(score);
        }

        assertThat(seen).containsExactlyInAnyOrder(1.0, 0.8, 0.5);
    }

    @Test
    void withNobodyDoubleBookedTheWholeCohortCanCome() {
        AvailabilitySnapshot snapshot = cohort(40, Map.of(), Map.of());

        assertThat(SubScores.attendance(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void aStudentWhoseOtherGroupMeetsThenIsCountedOut() {
        UUID clashing = UUID.randomUUID();
        AvailabilitySnapshot snapshot = cohort(4,
                Map.of(UUID.randomUUID(), Set.of(clashing)),
                Map.of(clashing, busy(LocalTime.of(11, 0), LocalTime.of(12, 0))));

        assertThat(SubScores.attendance(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(0.75, within(PRECISELY));
    }

    @Test
    void aStudentIsCountedOnceHoweverManyOfTheirGroupsClash() {
        UUID one = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        Map<UUID, Long> clashes = new LinkedHashMap<>();
        clashes.put(one, busy(LocalTime.of(11, 0), LocalTime.of(12, 0)));
        clashes.put(other, busy(LocalTime.of(10, 15), LocalTime.of(10, 45)));
        AvailabilitySnapshot snapshot = cohort(4,
                Map.of(UUID.randomUUID(), Set.of(one, other)), clashes);

        assertThat(SubScores.attendance(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(0.75, within(PRECISELY));
    }

    @Test
    void anotherGroupMeetingElsewhereInTheDayCostsNothing() {
        UUID elsewhere = UUID.randomUUID();
        AvailabilitySnapshot snapshot = cohort(4,
                Map.of(UUID.randomUUID(), Set.of(elsewhere)),
                Map.of(elsewhere, busy(LocalTime.of(15, 0), LocalTime.of(16, 0))));

        assertThat(SubScores.attendance(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void aClashThatOnlyCatchesTheTailOfTheSessionStillCountsOut() {
        UUID late = UUID.randomUUID();
        AvailabilitySnapshot snapshot = cohort(4,
                Map.of(UUID.randomUUID(), Set.of(late)),
                Map.of(late, busy(LocalTime.of(11, 15), LocalTime.of(12, 0))));

        assertThat(SubScores.attendance(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(0.75, within(PRECISELY));
    }

    @Test
    void aClassEndingExactlyWhenTheMakeUpStartsIsNoClash() {
        UUID before = UUID.randomUUID();
        AvailabilitySnapshot snapshot = cohort(4,
                Map.of(UUID.randomUUID(), Set.of(before)),
                Map.of(before, busy(LocalTime.of(8, 0), LocalTime.of(10, 0))));

        assertThat(SubScores.attendance(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void whenEverybodyIsDoubleBookedNobodyCanCome() {
        UUID clashing = UUID.randomUUID();
        Map<UUID, Set<UUID>> everyone = new LinkedHashMap<>();
        for (int student = 0; student < 4; student++) {
            everyone.put(UUID.randomUUID(), Set.of(clashing));
        }
        AvailabilitySnapshot snapshot = cohort(4, everyone,
                Map.of(clashing, busy(LocalTime.of(10, 0), LocalTime.of(11, 0))));

        assertThat(SubScores.attendance(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(0.0, within(PRECISELY));
        assertThat(SubScores.attendance(snapshot, at(LocalTime.of(14, 0))))
                .isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void theShareIsOutOfTheWholeCohortNotJustThoseWithOtherGroups() {
        UUID clashing = UUID.randomUUID();
        AvailabilitySnapshot snapshot = cohort(100,
                Map.of(UUID.randomUUID(), Set.of(clashing)),
                Map.of(clashing, busy(LocalTime.of(10, 0), LocalTime.of(11, 0))));

        assertThat(SubScores.attendance(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(0.99, within(PRECISELY));
    }

    @Test
    void aSessionNobodyIsEnrolledInIsNotADivisionByZero() {
        AvailabilitySnapshot snapshot = cohort(0, Map.of(), Map.of());

        assertThat(SubScores.attendance(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void attendanceNeverLeavesTheUnitRangeAndTellsTheSlotsApart() {
        UUID clashing = UUID.randomUUID();
        AvailabilitySnapshot snapshot = cohort(4,
                Map.of(UUID.randomUUID(), Set.of(clashing)),
                Map.of(clashing, busy(LocalTime.of(10, 0), LocalTime.of(11, 0))));
        Set<Double> seen = new LinkedHashSet<>();
        for (int slot = SlotGrid.slotOf(LocalTime.of(8, 0));
                slot <= SlotGrid.slotOf(LocalTime.of(18, 0)); slot++) {
            double score = SubScores.attendance(snapshot,
                    new Candidate(THE_DAY, slot, UUID.randomUUID()));
            assertThat(score).as("slot %d", slot).isBetween(0.0, 1.0);
            seen.add(score);
        }

        assertThat(seen).containsExactlyInAnyOrder(1.0, 0.75);
    }

    private static AvailabilitySnapshot cohort(int headcount, Map<UUID, Set<UUID>> memberships,
                                               Map<UUID, Long> otherBusyPerGroup) {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        Map<UUID, long[]> otherBusy = new LinkedHashMap<>();
        otherBusyPerGroup.forEach((id, busy) -> otherBusy.put(id, new long[] { busy }));
        return new AvailabilitySnapshot(SOFIA, List.of(THE_DAY), NINETY_MINUTES, headcount,
                Set.of(), UUID.randomUUID(), ORIGINAL, LocalTime.of(10, 0),
                new long[] { open }, new long[] { open },
                new long[] { SlotGrid.everyHalfHour() }, Map.of(), Map.of(),
                memberships, otherBusy, Map.of(), NO_TRAVEL, List.of(), List.of());
    }

    @Test
    void theMiddleOfTheTeachingDayLosesNothingToTheClock() {
        assertThat(SubScores.timeOfDay(noTimetable(), at(LocalTime.of(9, 0))))
                .isCloseTo(1.0, within(PRECISELY));
        assertThat(SubScores.timeOfDay(noTimetable(), at(LocalTime.of(15, 45))))
                .isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void theShouldersOfTheDayAreWorthEightTenths() {
        assertThat(SubScores.timeOfDay(noTimetable(), at(LocalTime.of(8, 0))))
                .isCloseTo(0.8, within(PRECISELY));
        assertThat(SubScores.timeOfDay(noTimetable(), at(LocalTime.of(16, 0))))
                .isCloseTo(0.8, within(PRECISELY));
        assertThat(SubScores.timeOfDay(noTimetable(), at(LocalTime.of(17, 45))))
                .isCloseTo(0.8, within(PRECISELY));
    }

    @Test
    void theEveningIsWorthFourTenths() {
        assertThat(SubScores.timeOfDay(noTimetable(), at(LocalTime.of(18, 0))))
                .isCloseTo(0.4, within(PRECISELY));
        assertThat(SubScores.timeOfDay(noTimetable(), at(LocalTime.of(19, 45))))
                .isCloseTo(0.4, within(PRECISELY));
    }

    @Test
    void whatFallsOutsideTheTeachingDayAltogetherIsWorthATenth() {
        assertThat(SubScores.timeOfDay(noTimetable(), at(LocalTime.of(7, 0))))
                .isCloseTo(0.1, within(PRECISELY));
        assertThat(SubScores.timeOfDay(noTimetable(), at(LocalTime.of(20, 0))))
                .isCloseTo(0.1, within(PRECISELY));
    }

    @Test
    void aStartOutsideTheHoursTheGroupsActuallyAttendIsDockedAFifth() {
        AvailabilitySnapshot snapshot = withBand(LocalTime.of(9, 0), LocalTime.of(12, 0));

        assertThat(SubScores.timeOfDay(snapshot, at(LocalTime.of(10, 0))))
                .isCloseTo(1.0, within(PRECISELY));
        assertThat(SubScores.timeOfDay(snapshot, at(LocalTime.of(14, 0))))
                .isCloseTo(0.8, within(PRECISELY));
    }

    @Test
    void theDockingAppliesOnTopOfTheHourAndOnlyWhereThereIsABand() {
        assertThat(SubScores.timeOfDay(withBand(LocalTime.of(9, 0), LocalTime.of(12, 0)),
                at(LocalTime.of(19, 0)))).isCloseTo(0.4 * 0.8, within(PRECISELY));
        assertThat(SubScores.timeOfDay(noTimetable(), at(LocalTime.of(19, 0))))
                .isCloseTo(0.4, within(PRECISELY));
    }

    @Test
    void theBandIsTheWholeTimetableAndNotOneDayOfIt() {
        UUID group = UUID.randomUUID();
        AvailabilitySnapshot snapshot = overTwoDays(group,
                busy(LocalTime.of(9, 0), LocalTime.of(10, 0)),
                busy(LocalTime.of(14, 0), LocalTime.of(15, 0)));

        assertThat(SubScores.timeOfDay(snapshot, at(LocalTime.of(12, 0))))
                .isCloseTo(1.0, within(PRECISELY));
        assertThat(SubScores.timeOfDay(snapshot, at(LocalTime.of(8, 0))))
                .isCloseTo(0.8 * 0.8, within(PRECISELY));
    }

    @Test
    void timeOfDayNeverLeavesTheUnitRangeAndTellsTheHoursApart() {
        AvailabilitySnapshot snapshot = withBand(LocalTime.of(8, 0), LocalTime.of(20, 0));
        Set<Double> seen = new LinkedHashSet<>();
        for (int slot = 0; slot + 6 <= SlotGrid.SLOTS_PER_DAY; slot++) {
            double score = SubScores.timeOfDay(snapshot,
                    new Candidate(THE_DAY, slot, UUID.randomUUID()));
            assertThat(score).as("slot %d", slot).isBetween(0.0, 1.0);
            seen.add(score);
        }

        assertThat(seen).contains(1.0, 0.8, 0.4).hasSizeGreaterThan(3);
    }

    @Test
    void aDayWithNothingOnItLeavesTheMostRoomForOneMore() {
        assertThat(SubScores.loadBalance(noTimetable(), at(LocalTime.of(10, 0)), COMFORT))
                .isCloseTo(1.0 - 1.5 / 6.0, within(PRECISELY));
    }

    @Test
    void aDayAlreadyAtItsLimitLeavesNoneAtAll() {
        AvailabilitySnapshot full = oneDay(busy(LocalTime.of(8, 0), LocalTime.of(12, 30)), 30);

        assertThat(SubScores.loadBalance(full, at(LocalTime.of(14, 0)), COMFORT))
                .isCloseTo(0.0, within(PRECISELY));
        assertThat(SubScores.loadBalance(noTimetable(), at(LocalTime.of(14, 0)), COMFORT))
                .isGreaterThan(0.5);
    }

    @Test
    void aDayBeyondComfortIsHeldAtNothingRatherThanGoingNegative() {
        AvailabilitySnapshot overloaded = oneDay(busy(LocalTime.of(8, 0), LocalTime.of(18, 0)), 30);

        assertThat(SubScores.loadBalance(overloaded, at(LocalTime.of(18, 30)), COMFORT))
                .isCloseTo(0.0, within(PRECISELY));
        assertThat(SubScores.loadBalance(oneDay(busy(LocalTime.of(8, 0), LocalTime.of(9, 0)), 30),
                at(LocalTime.of(18, 30)), COMFORT)).isGreaterThan(0.5);
    }

    @Test
    void theBiggerCohortDecidesHowLoadedTheDayIs() {
        UUID crowd = UUID.randomUUID();
        UUID few = UUID.randomUUID();
        Map<UUID, Long> taken = new LinkedHashMap<>();
        taken.put(crowd, 0L);
        taken.put(few, busy(LocalTime.of(8, 0), LocalTime.of(12, 30)));
        Map<UUID, Integer> sizes = new LinkedHashMap<>();
        sizes.put(crowd, 200);
        sizes.put(few, 20);

        double weighted = SubScores.loadBalance(groups(taken, sizes), at(LocalTime.of(14, 0)), COMFORT);

        assertThat(weighted).isCloseTo((200 * 0.75 + 20 * 0.0) / 220, within(PRECISELY));
        assertThat(weighted).isNotCloseTo(0.75 / 2, within(0.01));
    }

    @Test
    void loadBalanceNeverLeavesTheUnitRangeAndTellsTheDaysApart() {
        Set<Double> seen = new LinkedHashSet<>();
        for (int slots = 1; slots <= 41; slots += 4) {
            AvailabilitySnapshot snapshot = oneDay(
                    SlotGrid.run(SlotGrid.slotOf(LocalTime.of(8, 0)), slots), 30);
            double score = SubScores.loadBalance(snapshot, at(LocalTime.of(19, 0)), COMFORT);
            assertThat(score).as("%d slots taken", slots).isBetween(0.0, 1.0);
            seen.add(score);
        }

        assertThat(seen).hasSizeGreaterThan(3).contains(0.0);
    }

    private static AvailabilitySnapshot noTimetable() {
        return oneDay(0L, 30);
    }

    private static AvailabilitySnapshot withBand(LocalTime from, LocalTime to) {
        return oneDay(busy(from, to), 30);
    }

    private static AvailabilitySnapshot overTwoDays(UUID group, long firstDay, long secondDay) {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        Map<UUID, long[]> free = Map.of(group,
                new long[] { open & ~firstDay, open & ~secondDay });
        return new AvailabilitySnapshot(SOFIA, List.of(THE_DAY, THE_DAY.plusDays(1)),
                NINETY_MINUTES, 30, Set.of(), UUID.randomUUID(), ORIGINAL, LocalTime.of(10, 0),
                new long[] { open, open }, new long[] { open, open },
                new long[] { SlotGrid.everyHalfHour(), SlotGrid.everyHalfHour() },
                free, Map.of(group, 30), Map.of(), Map.of(), Map.of(), NO_TRAVEL, List.of(),
                List.of());
    }

    private static Candidate at(LocalTime start) {
        return new Candidate(THE_DAY, SlotGrid.slotOf(start), UUID.randomUUID());
    }

    private static long busy(LocalTime from, LocalTime to) {
        return SlotGrid.between(from, to);
    }

    private static AvailabilitySnapshot oneDay(long groupBusy, int size) {
        UUID group = UUID.randomUUID();
        return groups(Map.of(group, groupBusy), Map.of(group, size));
    }

    private static AvailabilitySnapshot groups(Map<UUID, Long> busyPerGroup,
                                               Map<UUID, Integer> sizes) {
        return groups(busyPerGroup, sizes, Map.of(), Map.of());
    }

    private static AvailabilitySnapshot groups(Map<UUID, Long> busyPerGroup,
                                               Map<UUID, Integer> sizes,
                                               Map<UUID, Set<UUID>> memberships,
                                               Map<UUID, Long> otherBusyPerGroup) {
        Map<UUID, long[]> otherBusy = new LinkedHashMap<>();
        otherBusyPerGroup.forEach((id, busy) -> otherBusy.put(id, new long[] { busy }));
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        Map<UUID, long[]> free = new LinkedHashMap<>();
        busyPerGroup.forEach((id, busy) -> free.put(id, new long[] { open & ~busy }));
        return new AvailabilitySnapshot(SOFIA, List.of(THE_DAY), NINETY_MINUTES, 30, Set.of(),
                UUID.randomUUID(), ORIGINAL, LocalTime.of(10, 0),
                new long[] { open }, new long[] { open },
                new long[] { SlotGrid.everyHalfHour() }, free, sizes,
                memberships, otherBusy, Map.of(), NO_TRAVEL, List.of(), List.of());
    }
}
