package com.classchange.makeup;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.Feature;
import com.classchange.availability.Leaning;
import com.classchange.availability.Preference;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.TravelTimes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ScoreBreakdownTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate THE_DAY = LocalDate.of(2026, 4, 20);
    private static final LocalTime TEN = LocalTime.of(10, 0);
    private static final UUID THE_ROOM = UUID.randomUUID();
    private static final double PRECISELY = 1e-9;

    @Test
    void everyCriterionIsScoredAndNoneIsLeftOut() {
        ScoreBreakdown breakdown = asGoodAsItGets();

        assertThat(breakdown.raw()).containsOnlyKeys(Criterion.values());
        assertThat(breakdown.weighted()).containsOnlyKeys(Criterion.values());
    }

    @Test
    void eachWeightedValueIsItsRawValueTimesItsWeight() {
        SuggestionPolicy policy = balanced();
        ScoreBreakdown breakdown = ScoreBreakdown.of(aMixedCandidate(), at(TEN), policy);

        for (Criterion criterion : Criterion.values()) {
            assertThat(breakdown.weighted().get(criterion))
                    .as("%s", criterion)
                    .isCloseTo(breakdown.raw().get(criterion) * policy.weights().get(criterion),
                            within(PRECISELY));
        }
    }

    @Test
    void theTotalIsTheSumOfTheWeightedValuesAndNothingElse() {
        ScoreBreakdown breakdown = ScoreBreakdown.of(aMixedCandidate(), at(TEN), balanced());

        double summed = breakdown.weighted().values().stream()
                .mapToDouble(Double::doubleValue).sum();

        assertThat(breakdown.total()).isCloseTo(summed, within(PRECISELY));
        assertThat(breakdown.total()).isLessThan(1.0);
    }

    @Test
    void aCandidateThatIsRightOnEveryCountScoresExactlyOne() {
        ScoreBreakdown breakdown = asGoodAsItGets();

        assertThat(breakdown.raw().values()).allSatisfy(score ->
                assertThat(score).isCloseTo(1.0, within(PRECISELY)));
        assertThat(breakdown.total()).isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void theTotalNeverLeavesTheUnitRangeAndTellsTheHoursApart() {
        Set<Double> seen = new LinkedHashSet<>();
        for (int slot = SlotGrid.slotOf(LocalTime.of(8, 0));
                slot <= SlotGrid.slotOf(LocalTime.of(19, 0)); slot++) {
            ScoreBreakdown breakdown = ScoreBreakdown.of(aMixedCandidate(),
                    new Candidate(THE_DAY, slot, THE_ROOM), balanced());

            assertThat(breakdown.total()).as("slot %d", slot).isBetween(0.0, 1.0);
            seen.add(breakdown.total());
        }

        assertThat(seen).hasSizeGreaterThan(3);
    }

    @Test
    void theWeightsOfThePolicyGivenAreUsedAndNoOthers() {
        Map<Criterion, Double> onlyAttendance = new EnumMap<>(Criterion.class);
        for (Criterion criterion : Criterion.values()) {
            onlyAttendance.put(criterion, criterion == Criterion.ATTENDANCE ? 1.0 : 0.0);
        }
        SuggestionPolicy single = new SuggestionPolicy(1, Preset.BEST_ATTENDANCE, onlyAttendance,
                0.85, 6.0);

        ScoreBreakdown breakdown = ScoreBreakdown.of(aMixedCandidate(), at(TEN), single);

        assertThat(breakdown.total())
                .isCloseTo(breakdown.raw().get(Criterion.ATTENDANCE), within(PRECISELY));
    }

    @Test
    void theBreakdownRemembersWhichPolicyMadeItSoAnOldRankingCanBeExplained() {
        Map<Criterion, Double> weights = new EnumMap<>(balanced().weights());
        SuggestionPolicy second = new SuggestionPolicy(2, Preset.FEWEST_EXTRA_TRIPS, weights,
                0.85, 6.0);

        ScoreBreakdown breakdown = ScoreBreakdown.of(aMixedCandidate(), at(TEN), second);

        assertThat(breakdown.policyVersion()).isEqualTo(2);
        assertThat(breakdown.preset()).isEqualTo(Preset.FEWEST_EXTRA_TRIPS);
    }

    @Test
    void howComfortableADayIsCountedComesFromThePolicyAndNotFromTheCode() {
        Map<Criterion, Double> onlyLoad = new EnumMap<>(Criterion.class);
        for (Criterion criterion : Criterion.values()) {
            onlyLoad.put(criterion, criterion == Criterion.LOAD_BALANCE ? 1.0 : 0.0);
        }
        AvailabilitySnapshot snapshot = aMixedCandidate();

        double shortDay = ScoreBreakdown.of(snapshot, at(TEN),
                new SuggestionPolicy(1, Preset.BALANCED, onlyLoad, 0.85, 3.0)).total();
        double longDay = ScoreBreakdown.of(snapshot, at(TEN),
                new SuggestionPolicy(1, Preset.BALANCED, onlyLoad, 0.85, 12.0)).total();

        assertThat(longDay).isGreaterThan(shortDay);
    }

    @Test
    void whatTheBreakdownHandsOutCannotBeChanged() {
        ScoreBreakdown breakdown = asGoodAsItGets();

        assertThat(breakdown.raw()).isUnmodifiable();
        assertThat(breakdown.weighted()).isUnmodifiable();
    }

    private static Candidate at(LocalTime start) {
        return new Candidate(THE_DAY, SlotGrid.slotOf(start), THE_ROOM);
    }

    private static SuggestionPolicy balanced() {
        Map<Criterion, Double> weights = new EnumMap<>(Criterion.class);
        weights.put(Criterion.ATTENDANCE, 0.32);
        weights.put(Criterion.RECENCY, 0.18);
        weights.put(Criterion.ADJACENCY, 0.14);
        weights.put(Criterion.TIME_OF_DAY, 0.10);
        weights.put(Criterion.ROOM_FIT, 0.08);
        weights.put(Criterion.INSTRUCTOR_PREFERENCE, 0.08);
        weights.put(Criterion.LOAD_BALANCE, 0.06);
        weights.put(Criterion.TRAVEL, 0.04);
        return new SuggestionPolicy(1, Preset.BALANCED, weights, 0.85, 6.0);
    }

    private static ScoreBreakdown asGoodAsItGets() {
        return ScoreBreakdown.of(nothingToHoldAgainstIt(), at(TEN), balanced());
    }

    private static AvailabilitySnapshot nothingToHoldAgainstIt() {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        List<Preference> prefers = List.of(new Preference(0,
                SlotGrid.slotOf(LocalTime.of(9, 0)), SlotGrid.slotOf(LocalTime.of(13, 0)),
                Leaning.PREFERRED));
        return new AvailabilitySnapshot(SOFIA, List.of(THE_DAY), Duration.ofMinutes(90), 30,
                Set.of(), THE_ROOM, THE_DAY, TEN, new long[] { open }, new long[] { open },
                new long[] { SlotGrid.everyHalfHour() }, Map.of(), Map.of(), Map.of(), Map.of(),
                Map.of(), TravelTimes.assuming(20), prefers,
                List.of(new RoomSlots(THE_ROOM, UUID.randomUUID(), 30, Set.<Feature>of(),
                        new long[] { open })));
    }

    private static AvailabilitySnapshot aMixedCandidate() {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        UUID group = UUID.randomUUID();
        UUID building = UUID.randomUUID();
        long busy = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(9, 0));
        return new AvailabilitySnapshot(SOFIA, List.of(THE_DAY), Duration.ofMinutes(90), 30,
                Set.of(), UUID.randomUUID(), THE_DAY.minusDays(10), TEN,
                new long[] { open & ~busy }, new long[] { open },
                new long[] { SlotGrid.everyHalfHour() },
                Map.of(group, new long[] { open & ~busy }), Map.of(group, 30), Map.of(), Map.of(),
                Map.of(), TravelTimes.assuming(20), List.of(),
                List.of(new RoomSlots(THE_ROOM, building, 120, Set.<Feature>of(),
                        new long[] { open })));
    }
}
