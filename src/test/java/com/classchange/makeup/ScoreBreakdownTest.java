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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ScoreBreakdownTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate THE_DAY = LocalDate.of(2026, 4, 20);
    private static final LocalTime TEN = LocalTime.of(10, 0);
    private static final UUID THE_ROOM = UUID.randomUUID();
    private static final double PRECISELY = 1e-9;

    @Test
    void theDefaultWeightsAddUpToExactlyOne() {
        double total = Criterion.defaultWeights().values().stream()
                .mapToDouble(Double::doubleValue).sum();

        assertThat(total).isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void everyCriterionIsScoredAndNoneIsLeftOut() {
        ScoreBreakdown breakdown = asGoodAsItGets();

        assertThat(breakdown.raw()).containsOnlyKeys(Criterion.values());
        assertThat(breakdown.weighted()).containsOnlyKeys(Criterion.values());
    }

    @Test
    void eachWeightedValueIsItsRawValueTimesItsWeight() {
        ScoreBreakdown breakdown = ScoreBreakdown.of(aMixedCandidate(), at(TEN),
                Criterion.defaultWeights());

        for (Criterion criterion : Criterion.values()) {
            assertThat(breakdown.weighted().get(criterion))
                    .as("%s", criterion)
                    .isCloseTo(breakdown.raw().get(criterion) * criterion.defaultWeight(),
                            within(PRECISELY));
        }
    }

    @Test
    void theTotalIsTheSumOfTheWeightedValuesAndNothingElse() {
        ScoreBreakdown breakdown = ScoreBreakdown.of(aMixedCandidate(), at(TEN),
                Criterion.defaultWeights());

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
                    new Candidate(THE_DAY, slot, THE_ROOM), Criterion.defaultWeights());

            assertThat(breakdown.total()).as("slot %d", slot).isBetween(0.0, 1.0);
            seen.add(breakdown.total());
        }

        assertThat(seen).hasSizeGreaterThan(3);
    }

    @Test
    void weightsOfTheirOwnAreHonouredRatherThanTheDefaults() {
        Map<Criterion, Double> onlyAttendance = new EnumMap<>(Criterion.class);
        for (Criterion criterion : Criterion.values()) {
            onlyAttendance.put(criterion, criterion == Criterion.ATTENDANCE ? 1.0 : 0.0);
        }

        ScoreBreakdown breakdown = ScoreBreakdown.of(aMixedCandidate(), at(TEN), onlyAttendance);

        assertThat(breakdown.total())
                .isCloseTo(breakdown.raw().get(Criterion.ATTENDANCE), within(PRECISELY));
    }

    @Test
    void aWeightingThatForgetsACriterionIsRefusedRatherThanTreatedAsZero() {
        Map<Criterion, Double> incomplete = new EnumMap<>(Criterion.defaultWeights());
        incomplete.remove(Criterion.TRAVEL);

        assertThatThrownBy(() -> ScoreBreakdown.of(aMixedCandidate(), at(TEN), incomplete))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("TRAVEL");
    }

    @Test
    void whatTheBreakdownHandsOutCannotBeChanged() {
        ScoreBreakdown breakdown = asGoodAsItGets();

        assertThatThrownBy(() -> breakdown.raw().put(Criterion.TRAVEL, 0.0))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> breakdown.weighted().put(Criterion.TRAVEL, 0.0))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private static Candidate at(LocalTime start) {
        return new Candidate(THE_DAY, SlotGrid.slotOf(start), THE_ROOM);
    }

    private static ScoreBreakdown asGoodAsItGets() {
        return ScoreBreakdown.of(nothingToHoldAgainstIt(), at(TEN), Criterion.defaultWeights());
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
