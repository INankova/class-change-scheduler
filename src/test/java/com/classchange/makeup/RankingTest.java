package com.classchange.makeup;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.Feature;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.TravelTimes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RankingTest {

    private static Candidate leading(Suggestion offer) {
        return switch (offer.sitting()) {
            case Sitting.Once(Candidate only) -> only;
            case Sitting.Twice(Candidate first, _) -> first;
        };
    }

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);
    private static final int DAYS = 5;
    private static final UUID BIG_ROOM = UUID.randomUUID();
    private static final UUID SMALL_ROOM = UUID.randomUUID();
    private static final LocalTime THE_CLASH = LocalTime.of(10, 0);

    @Test
    void aSlotBelowTheFloorSitsUnderEveryRecommendedOneHoweverWellItScores() {
        List<Candidate> candidates = List.of(
                on(0, THE_CLASH), on(1, LocalTime.of(18, 30)), on(2, LocalTime.of(19, 0)));

        Ranking ranking = Ranking.of(aCohort(), Sitting.each(candidates), ignoringAttendance(), Set.of());

        assertThat(tiersOf(ranking.all()))
                .containsExactly(Tier.RECOMMENDED, Tier.RECOMMENDED, Tier.COMPROMISE);
        assertThat(ranking.all().getLast().score().total())
                .isGreaterThan(ranking.all().getFirst().score().total());
    }

    @Test
    void aSlotExactlyAtTheFloorIsStillRecommendedAndOneStudentMoreIsNot() {
        List<Candidate> justAtIt = List.of(on(0, THE_CLASH));

        assertThat(tiersOf(Ranking.of(aCohort(20, 3), Sitting.each(justAtIt), balanced(), Set.of()).all()))
                .containsExactly(Tier.RECOMMENDED);
        assertThat(tiersOf(Ranking.of(aCohort(20, 4), Sitting.each(justAtIt), balanced(), Set.of()).all()))
                .containsExactly(Tier.COMPROMISE);
    }

    @Test
    void theCompromiseTierStaysHiddenWhileThereAreThreeRecommendedSlots() {
        List<Candidate> candidates = List.of(on(0, THE_CLASH), on(1, LocalTime.of(10, 0)),
                on(2, LocalTime.of(10, 0)), on(3, LocalTime.of(10, 0)));

        Ranking ranking = Ranking.of(aCohort(), Sitting.each(candidates), balanced(), Set.of());

        assertThat(tiersOf(ranking.shown())).containsOnly(Tier.RECOMMENDED).hasSize(3);
        assertThat(tiersOf(ranking.all())).contains(Tier.COMPROMISE);
    }

    @Test
    void theCompromiseTierAppearsOnlyOnceTheRecommendedSlotsRunShort() {
        List<Candidate> candidates = List.of(on(0, THE_CLASH), on(1, LocalTime.of(10, 0)),
                on(2, LocalTime.of(10, 0)));

        Ranking ranking = Ranking.of(aCohort(), Sitting.each(candidates), balanced(), Set.of());

        assertThat(tiersOf(ranking.shown()))
                .containsExactly(Tier.RECOMMENDED, Tier.RECOMMENDED, Tier.COMPROMISE);
    }

    @Test
    void atMostFiveAreShownAndTheRestWaitBehindShowAllOptions() {
        List<Candidate> candidates = new ArrayList<>();
        for (int day = 1; day < DAYS; day++) {
            candidates.add(on(day, LocalTime.of(9, 0)));
            candidates.add(on(day, LocalTime.of(14, 0)));
        }

        Ranking ranking = Ranking.of(aCohort(), Sitting.each(candidates), balanced(), Set.of());

        assertThat(ranking.shown()).hasSize(5);
        assertThat(ranking.all()).hasSize(8);
        assertThat(ranking.all()).containsAll(ranking.shown());
    }

    @Test
    void fiveSlotsOnOneMorningAreOneOptionAndNotFive() {
        List<Candidate> candidates = new ArrayList<>();
        for (int quarter = 0; quarter < 5; quarter++) {
            candidates.add(new Candidate(MONDAY.plusDays(1),
                    SlotGrid.slotOf(LocalTime.of(9, 0)) + quarter, BIG_ROOM));
        }
        candidates.add(on(2, LocalTime.of(9, 0)));
        candidates.add(on(3, LocalTime.of(9, 0)));

        Ranking ranking = Ranking.of(aCohort(), Sitting.each(candidates), balanced(), Set.of());

        assertThat(ranking.shown()).hasSize(5);
        assertThat(datesOf(ranking.shown().subList(0, 3))).doesNotHaveDuplicates();
    }

    @Test
    void theTopFiveSpanAtLeastThreeDaysWhenThreeDaysAreThereToBeHad() {
        List<Candidate> candidates = new ArrayList<>();
        for (int quarter = 0; quarter < 8; quarter++) {
            candidates.add(new Candidate(MONDAY.plusDays(1),
                    SlotGrid.slotOf(LocalTime.of(9, 0)) + quarter, BIG_ROOM));
            candidates.add(new Candidate(MONDAY.plusDays(1),
                    SlotGrid.slotOf(LocalTime.of(14, 0)) + quarter, BIG_ROOM));
        }
        candidates.add(on(2, LocalTime.of(19, 0)));
        candidates.add(on(3, LocalTime.of(19, 0)));

        Ranking ranking = Ranking.of(aCohort(), Sitting.each(candidates), balanced(), Set.of());

        assertThat(new LinkedHashSet<>(datesOf(ranking.shown())))
                .hasSizeGreaterThanOrEqualTo(3);
    }

    @Test
    void withFewerHalfDaysThanFiveTheRestIsBackfilledFromTheFullRanking() {
        List<Candidate> candidates = new ArrayList<>();
        for (int quarter = 0; quarter < 6; quarter++) {
            candidates.add(new Candidate(MONDAY.plusDays(1),
                    SlotGrid.slotOf(LocalTime.of(9, 0)) + quarter, BIG_ROOM));
        }

        Ranking ranking = Ranking.of(aCohort(), Sitting.each(candidates), balanced(), Set.of());

        assertThat(ranking.shown()).hasSize(5);
        assertThat(datesOf(ranking.shown())).containsOnly(MONDAY.plusDays(1));
    }

    @Test
    void theSameTimetableAskedTwiceComesBackInTheSameOrder() {
        List<Candidate> candidates = new ArrayList<>();
        for (int day = 1; day < DAYS; day++) {
            candidates.add(on(day, LocalTime.of(9, 0)));
            candidates.add(on(day, LocalTime.of(14, 0)));
        }

        Ranking once = Ranking.of(aCohort(), Sitting.each(candidates), balanced(), Set.of());
        Ranking twice = Ranking.of(aCohort(), Sitting.each(candidates), balanced(), Set.of());

        assertThat(labelsOf(once.all())).isEqualTo(labelsOf(twice.all()));
        assertThat(labelsOf(once.shown())).isEqualTo(labelsOf(twice.shown()));
    }

    @Test
    void slotsThatScoreAlikeAreSeparatedByDateThenStartThenCapacityThenRoom() {
        List<Candidate> candidates = new ArrayList<>();
        for (int day = 2; day >= 1; day--) {
            for (LocalTime start : List.of(LocalTime.of(10, 0), LocalTime.of(9, 0))) {
                for (UUID room : List.of(BIG_ROOM, SMALL_ROOM)) {
                    candidates.add(new Candidate(MONDAY.plusDays(day),
                            SlotGrid.slotOf(start), room));
                }
            }
        }

        Ranking ranking = Ranking.of(plainDays(), Sitting.each(candidates), onlyTheHourOfTheDay(), Set.of());

        assertThat(ranking.all()).extracting(Suggestion::score)
                .extracting(ScoreBreakdown::total).containsOnly(1.0);
        assertThat(labelsOf(ranking.all())).containsExactly(
                label(1, LocalTime.of(9, 0), SMALL_ROOM), label(1, LocalTime.of(9, 0), BIG_ROOM),
                label(1, LocalTime.of(10, 0), SMALL_ROOM),
                label(1, LocalTime.of(10, 0), BIG_ROOM),
                label(2, LocalTime.of(9, 0), SMALL_ROOM), label(2, LocalTime.of(9, 0), BIG_ROOM),
                label(2, LocalTime.of(10, 0), SMALL_ROOM),
                label(2, LocalTime.of(10, 0), BIG_ROOM));
    }

    @Test
    void nothingFeasibleMeansNothingShownRatherThanAnEmptyRowOfFive() {
        Ranking ranking = Ranking.of(aCohort(), List.of(), balanced(), Set.of());

        assertThat(ranking.shown()).isEmpty();
        assertThat(ranking.all()).isEmpty();
    }

    @Test
    void whatTheRankingHandsOutCannotBeChanged() {
        Ranking ranking = Ranking.of(aCohort(), Sitting.each(List.of(on(1, LocalTime.of(9, 0)))),
                balanced(), Set.of());

        assertThat(ranking.shown()).isUnmodifiable();
        assertThat(ranking.all()).isUnmodifiable();
    }

    @Test
    void theHighestScoringSlotLeadsAndTheRestFollowInOrder() {
        List<Candidate> candidates = List.of(on(1, LocalTime.of(19, 0)),
                on(2, LocalTime.of(10, 0)), on(3, LocalTime.of(16, 30)));

        Ranking ranking = Ranking.of(aCohort(), Sitting.each(candidates), balanced(), Set.of());

        List<Double> totals = ranking.all().stream()
                .map(offer -> offer.score().total()).toList();

        assertThat(totals).isSortedAccordingTo(Comparator.reverseOrder());
        assertThat(totals.getFirst()).isGreaterThan(totals.getLast());
        assertThat(ranking.shown().getFirst()).isEqualTo(ranking.all().getFirst());
    }

    @Test
    void aMorningAndAnAfternoonOnTheSameDayAreTwoOptionsAndNotOne() {
        List<Candidate> candidates = new ArrayList<>();
        for (int quarter = 0; quarter < 3; quarter++) {
            for (int day = 1; day <= 2; day++) {
                candidates.add(new Candidate(MONDAY.plusDays(day),
                        SlotGrid.slotOf(LocalTime.of(9, 0)) + quarter, BIG_ROOM));
                candidates.add(new Candidate(MONDAY.plusDays(day),
                        SlotGrid.slotOf(LocalTime.of(14, 0)) + quarter, BIG_ROOM));
            }
        }

        Ranking ranking = Ranking.of(aCohort(), Sitting.each(candidates), balanced(), Set.of());

        assertThat(halfDaysIn(ranking.shown())).hasSize(4);
    }

    private static Set<String> halfDaysIn(List<Suggestion> suggestions) {
        Set<String> halves = new LinkedHashSet<>();
        suggestions.forEach(offer -> halves.add(leading(offer).date()
                + (leading(offer).startSlot() < SlotGrid.slotOf(LocalTime.of(12, 0))
                        ? " morning" : " afternoon")));
        return halves;
    }

    private static Candidate on(int day, LocalTime start) {
        return new Candidate(MONDAY.plusDays(day), SlotGrid.slotOf(start), BIG_ROOM);
    }

    private static List<Tier> tiersOf(List<Suggestion> suggestions) {
        return suggestions.stream().map(Suggestion::tier).toList();
    }

    private static List<LocalDate> datesOf(List<Suggestion> suggestions) {
        return suggestions.stream().map(suggestion -> leading(suggestion).date()).toList();
    }

    private static List<String> labelsOf(List<Suggestion> suggestions) {
        return suggestions.stream().map(suggestion -> leading(suggestion).date()
                + " " + leading(suggestion).startSlot()
                + " " + leading(suggestion).roomId()).toList();
    }

    private static String label(int day, LocalTime start, UUID room) {
        return MONDAY.plusDays(day) + " " + SlotGrid.slotOf(start) + " " + room;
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

    private static SuggestionPolicy ignoringAttendance() {
        return weighing(Criterion.TIME_OF_DAY);
    }

    private static SuggestionPolicy onlyTheHourOfTheDay() {
        return weighing(Criterion.TIME_OF_DAY);
    }

    private static SuggestionPolicy weighing(Criterion only) {
        Map<Criterion, Double> weights = new EnumMap<>(Criterion.class);
        for (Criterion criterion : Criterion.values()) {
            weights.put(criterion, criterion == only ? 1.0 : 0.0);
        }
        return new SuggestionPolicy(1, Preset.BALANCED, weights, 0.85, 6.0);
    }

    private static AvailabilitySnapshot aCohort() {
        return aCohort(30, 20);
    }

    private static AvailabilitySnapshot aCohort(int headcount, int keptAway) {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        long[] everyDayOpen = new long[DAYS];
        long[] clash = new long[DAYS];
        for (int day = 0; day < DAYS; day++) {
            everyDayOpen[day] = open;
        }
        clash[0] = SlotGrid.between(THE_CLASH, LocalTime.of(11, 30));

        UUID theGroup = UUID.randomUUID();
        UUID elsewhere = UUID.randomUUID();
        Map<UUID, Set<UUID>> who = new LinkedHashMap<>();
        for (int student = 0; student < headcount; student++) {
            who.put(UUID.randomUUID(), student < keptAway ? Set.of(elsewhere) : Set.<UUID>of());
        }

        return new AvailabilitySnapshot(SOFIA, days(), Duration.ofMinutes(90), headcount,
                Set.of(), BIG_ROOM, MONDAY, LocalTime.of(10, 0), everyDayOpen, everyDayOpen,
                periodStarts(), Map.of(theGroup, everyDayOpen.clone()),
                Map.of(theGroup, headcount), who,
                Map.of(elsewhere, clash), Map.of(theGroup, List.of()),
                TravelTimes.assuming(20), List.of(), rooms(everyDayOpen));
    }

    private static AvailabilitySnapshot plainDays() {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        long[] everyDayOpen = new long[DAYS];
        for (int day = 0; day < DAYS; day++) {
            everyDayOpen[day] = open;
        }
        return new AvailabilitySnapshot(SOFIA, days(), Duration.ofMinutes(90), 30, Set.of(),
                BIG_ROOM, MONDAY, LocalTime.of(10, 0), everyDayOpen, everyDayOpen, periodStarts(),
                Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), TravelTimes.assuming(20),
                List.of(), rooms(everyDayOpen));
    }

    private static List<RoomSlots> rooms(long[] free) {
        UUID building = UUID.randomUUID();
        return List.of(new RoomSlots(BIG_ROOM, building, 80, Set.<Feature>of(), free),
                new RoomSlots(SMALL_ROOM, building, 40, Set.<Feature>of(), free));
    }

    private static List<LocalDate> days() {
        List<LocalDate> days = new ArrayList<>();
        for (int day = 0; day < DAYS; day++) {
            days.add(MONDAY.plusDays(day));
        }
        return days;
    }

    private static long[] periodStarts() {
        long[] everyQuarter = new long[DAYS];
        for (int day = 0; day < DAYS; day++) {
            everyQuarter[day] = SlotGrid.wholeDay();
        }
        return everyQuarter;
    }
}
