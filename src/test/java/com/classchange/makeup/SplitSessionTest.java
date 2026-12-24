package com.classchange.makeup;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.Feature;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.TravelTimes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SplitSessionTest {

    private static Outcome.Found found(Outcome outcome) {
        assertThat(outcome).isInstanceOf(Outcome.Found.class);
        return (Outcome.Found) outcome;
    }

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);
    private static final Instant LONG_AGO = MONDAY.minusDays(60)
            .atStartOfDay(SOFIA).toInstant();
    private static final UUID THE_ROOM = UUID.randomUUID();
    private static final Duration WHOLE = Duration.ofMinutes(90);
    private static final Duration HALF = Duration.ofMinutes(45);

    @Test
    void aPairIsOfferedOnlyOnceTheRungThatAllowsItHasBeenReached() {
        Outcome.Found climb = found(Ladder.climb(onlyHalvesEverFit(), LONG_AGO));

        assertThat(climb.applied()).contains(Relaxation.TWO_HALF_SESSIONS);
        assertThat(climb.ranking().all()).isNotEmpty()
                .allSatisfy(offer -> assertThat(offer.sitting())
                        .isInstanceOf(Sitting.Twice.class));
    }

    @Test
    void theSplitIsTheLastThingTriedAndNotTheFirst() {
        Asked asked = new Asked(onlyHalvesEverFit());

        Ladder.climb(asked, LONG_AGO);

        assertThat(asked.everyRequest.getLast()).contains(Relaxation.TWO_HALF_SESSIONS);
        assertThat(asked.everyRequest.subList(0, asked.everyRequest.size() - 1))
                .allSatisfy(request ->
                        assertThat(request).doesNotContain(Relaxation.TWO_HALF_SESSIONS));
    }

    @Test
    void theTwoHalvesNeverFallOnTheSameDay() {
        Outcome.Found climb = found(Ladder.climb(onlyHalvesEverFit(), LONG_AGO));

        assertThat(climb.ranking().all()).isNotEmpty().allSatisfy(offer -> {
            Sitting.Twice pair = (Sitting.Twice) offer.sitting();
            assertThat(pair.first().date()).isNotEqualTo(pair.second().date());
        });
    }

    @Test
    void theEarlierHalfIsAlwaysTheFirstOfTheTwo() {
        Outcome.Found climb = found(Ladder.climb(onlyHalvesEverFit(), LONG_AGO));

        assertThat(climb.ranking().all()).isNotEmpty().allSatisfy(offer -> {
            Sitting.Twice pair = (Sitting.Twice) offer.sitting();
            assertThat(pair.first().date()).isBefore(pair.second().date());
        });
    }

    @Test
    void oneFeasibleDayCannotBeSplitInTwoAndSaysWhyInstead() {
        Outcome outcome = Ladder.climb(loosened ->
                loosened.contains(Relaxation.TWO_HALF_SESSIONS)
                        ? halvesOn(List.of(MONDAY), aRoom(80, Set.of()), HALF)
                        : nothingFits(), LONG_AGO);

        assertThat(outcome).isInstanceOf(Outcome.NothingFound.class);
    }

    @Test
    void onlyTheBestSlotOfEachDayIsOfferedAsAHalf() {
        Outcome.Found climb = found(Ladder.climb(onlyHalvesEverFit(), LONG_AGO));

        List<LocalDate> everyHalf = new ArrayList<>();
        climb.ranking().all().forEach(offer -> {
            Sitting.Twice pair = (Sitting.Twice) offer.sitting();
            everyHalf.add(pair.first().date());
            everyHalf.add(pair.second().date());
        });
        assertThat(everyHalf).isNotEmpty();
        assertThat(startSlotsPerDay(climb)).allSatisfy((date, starts) ->
                assertThat(starts).as("day %s", date).hasSize(1));
    }

    @Test
    void theHalfOfferedForADayIsTheBestSlotOfThatDayAndNotMerelyOneOfThem() {
        Outcome.Found climb = found(Ladder.climb(onlyHalvesEverFit(), LONG_AGO));
        AvailabilitySnapshot snapshot = halvesOn(threeDays(), aRoom(80, Set.of()), HALF)
                .snapshot();

        Sitting.Twice pair = (Sitting.Twice) climb.ranking().all().getFirst().sitting();
        for (Candidate half : List.of(pair.first(), pair.second())) {
            double chosen = ScoreBreakdown.of(snapshot, half, balanced()).total();
            for (Candidate rival : SlotFinder.find(snapshot, LONG_AGO)) {
                if (rival.date().equals(half.date())) {
                    assertThat(ScoreBreakdown.of(snapshot, rival, balanced()).total())
                            .as("slot %s beats the chosen %s", rival, half)
                            .isLessThanOrEqualTo(chosen);
                }
            }
        }
    }

    @Test
    void aPairScoresAsTheWorseOfItsTwoHalvesOnEveryCriterionButAttendance() {
        AvailabilitySnapshot snapshot = halvesOn(threeDays(), aRoom(80, Set.of()), HALF)
                .snapshot();
        Candidate early = new Candidate(MONDAY, SlotGrid.slotOf(LocalTime.of(9, 0)), THE_ROOM);
        Candidate late = new Candidate(MONDAY.plusDays(2),
                SlotGrid.slotOf(LocalTime.of(19, 0)), THE_ROOM);

        ScoreBreakdown pair = ScoreBreakdown.of(snapshot, new Sitting.Twice(early, late),
                balanced());
        ScoreBreakdown first = ScoreBreakdown.of(snapshot, early, balanced());
        ScoreBreakdown second = ScoreBreakdown.of(snapshot, late, balanced());

        for (Criterion criterion : Criterion.values()) {
            if (criterion == Criterion.ATTENDANCE) {
                continue;
            }
            assertThat(pair.raw().get(criterion)).as("%s", criterion)
                    .isEqualTo(Math.min(first.raw().get(criterion),
                            second.raw().get(criterion)));
        }
        assertThat(pair.total()).isLessThanOrEqualTo(Math.max(first.total(), second.total()));
    }

    @Test
    void attendanceForAPairCountsOnlyThoseWhoCanAttendBothHalves() {
        AvailabilitySnapshot snapshot = tenClashOnEachOfTwoDays();
        Candidate first = new Candidate(MONDAY, SlotGrid.slotOf(LocalTime.of(9, 0)), THE_ROOM);
        Candidate second = new Candidate(MONDAY.plusDays(1),
                SlotGrid.slotOf(LocalTime.of(9, 0)), THE_ROOM);

        double alone = ScoreBreakdown.of(snapshot, first, balanced())
                .raw().get(Criterion.ATTENDANCE);
        double together = ScoreBreakdown.of(snapshot, new Sitting.Twice(first, second),
                balanced()).raw().get(Criterion.ATTENDANCE);

        assertThat(alone).isEqualTo(20.0 / 30.0);
        assertThat(together).isEqualTo(10.0 / 30.0);
    }

    @Test
    void theSecondHalfIsHeldToWhatIsNeverRelaxedJustAsTheFirstIs() {
        UUID plainRoom = UUID.randomUUID();
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 30));
        List<RoomSlots> aLabThenAPlainRoom = List.of(
                new RoomSlots(THE_ROOM, UUID.randomUUID(), 80, Set.of(Feature.LAB),
                        new long[] { open, 0L }),
                new RoomSlots(plainRoom, UUID.randomUUID(), 80, Set.<Feature>of(),
                        new long[] { 0L, open }));
        Function<Set<Relaxation>, Attempt> theSecondHalfLacksTheLab = loosened ->
                loosened.contains(Relaxation.TWO_HALF_SESSIONS)
                        ? withRequired(halvesOn(twoDays(), aLabThenAPlainRoom, HALF),
                                Set.of(Feature.LAB))
                        : withRequired(nothingFits(), Set.of(Feature.LAB));

        assertThatThrownBy(() -> Ladder.climb(theSecondHalfLacksTheLab, LONG_AGO))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LAB")
                .hasMessageContaining(plainRoom.toString());
    }

    @Test
    void twoHalvesMayNotTogetherRunLongerThanTheWholeSession() {
        Function<Set<Relaxation>, Attempt> neverShortened = loosened ->
                loosened.contains(Relaxation.TWO_HALF_SESSIONS)
                        ? halvesOn(threeDays(), aRoom(80, Set.of()), WHOLE)
                        : nothingFits();

        assertThatThrownBy(() -> Ladder.climb(neverShortened, LONG_AGO))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PT1H30M");
    }

    @Test
    void aSplitThatWasNeverAskedForIsNotDressedUpAsOne() {
        Outcome.Found climb = found(Ladder.climb(loosened -> halvesOn(threeDays(), aRoom(80, Set.of()), WHOLE),
                LONG_AGO));

        assertThat(climb.applied()).isEmpty();
        assertThat(climb.ranking().all()).isNotEmpty()
                .allSatisfy(offer -> assertThat(offer.sitting())
                        .isInstanceOf(Sitting.Once.class));
    }

    private static Map<LocalDate, Set<Integer>> startSlotsPerDay(Outcome.Found climb) {
        Map<LocalDate, Set<Integer>> starts = new LinkedHashMap<>();
        climb.ranking().all().forEach(offer -> {
            Sitting.Twice pair = (Sitting.Twice) offer.sitting();
            for (Candidate half : List.of(pair.first(), pair.second())) {
                starts.computeIfAbsent(half.date(), day -> new java.util.LinkedHashSet<>())
                        .add(half.startSlot());
            }
        });
        return starts;
    }

    private static Function<Set<Relaxation>, Attempt> onlyHalvesEverFit() {
        return loosened -> loosened.contains(Relaxation.TWO_HALF_SESSIONS)
                ? halvesOn(threeDays(), aRoom(80, Set.of()), HALF) : nothingFits();
    }

    private static List<LocalDate> threeDays() {
        return List.of(MONDAY, MONDAY.plusDays(1), MONDAY.plusDays(2));
    }

    private static Attempt nothingFits() {
        return halvesOn(threeDays(),
                List.of(new RoomSlots(THE_ROOM, UUID.randomUUID(), 80, Set.<Feature>of(),
                        new long[] { 0L, 0L, 0L })), WHOLE);
    }

    private static Attempt halvesOn(List<LocalDate> days, List<RoomSlots> rooms,
                                    Duration duration) {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 30));
        long[] everyDay = new long[days.size()];
        long[] starts = new long[days.size()];
        java.util.Arrays.fill(everyDay, open);
        java.util.Arrays.fill(starts, SlotGrid.everyHalfHour());
        return new Attempt(new AvailabilitySnapshot(SOFIA, days, duration, 30, Set.of(),
                THE_ROOM, MONDAY.minusDays(7), LocalTime.of(10, 0), everyDay, everyDay,
                starts, Map.of(), Map.of(), noClashes(), Map.of(), Map.of(),
                TravelTimes.assuming(20), List.of(), rooms), balanced());
    }

    private static Attempt withRequired(Attempt attempt, Set<Feature> required) {
        return new Attempt(withRequired(attempt.snapshot(), required), attempt.policy());
    }

    private static List<LocalDate> twoDays() {
        return List.of(MONDAY, MONDAY.plusDays(1));
    }

    private static AvailabilitySnapshot withRequired(AvailabilitySnapshot snapshot,
                                                     Set<Feature> required) {
        return new AvailabilitySnapshot(snapshot.campusZone(), snapshot.days(),
                snapshot.sessionDuration(), snapshot.distinctHeadcount(), required,
                snapshot.originalRoomId(), snapshot.originalDate(), snapshot.originalStartTime(),
                snapshot.instructorFree(), snapshot.calendarOpen(), snapshot.periodStarts(),
                snapshot.groupFree(), snapshot.groupSizes(), snapshot.studentMemberships(),
                snapshot.otherGroupBusy(), snapshot.groupSessions(), snapshot.travelTimes(),
                snapshot.instructorPreferences(), snapshot.eligibleRooms());
    }

    private static AvailabilitySnapshot tenClashOnEachOfTwoDays() {
        List<LocalDate> days = List.of(MONDAY, MONDAY.plusDays(1));
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 30));
        UUID mondayGroup = UUID.randomUUID();
        UUID tuesdayGroup = UUID.randomUUID();
        Map<UUID, Set<UUID>> who = new LinkedHashMap<>();
        for (int student = 0; student < 30; student++) {
            who.put(UUID.randomUUID(), student < 10 ? Set.of(mondayGroup)
                    : student < 20 ? Set.of(tuesdayGroup) : Set.<UUID>of());
        }
        return new AvailabilitySnapshot(SOFIA, days, HALF, 30, Set.of(), THE_ROOM,
                MONDAY.minusDays(7), LocalTime.of(10, 0), new long[] { open, open },
                new long[] { open, open },
                new long[] { SlotGrid.everyHalfHour(), SlotGrid.everyHalfHour() },
                Map.of(), Map.of(), who,
                Map.of(mondayGroup, new long[] { open, 0L },
                        tuesdayGroup, new long[] { 0L, open }),
                Map.of(), TravelTimes.assuming(20), List.of(), aRoom(80, Set.of()));
    }

    private static Map<UUID, Set<UUID>> noClashes() {
        Map<UUID, Set<UUID>> who = new LinkedHashMap<>();
        for (int student = 0; student < 30; student++) {
            who.put(UUID.randomUUID(), Set.<UUID>of());
        }
        return who;
    }

    private static List<RoomSlots> aRoom(int capacity, Set<Feature> features) {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 30));
        return List.of(new RoomSlots(THE_ROOM, UUID.randomUUID(), capacity, features,
                new long[] { open, open, open }));
    }

    private static final class Asked implements Function<Set<Relaxation>, Attempt> {

        private final List<Set<Relaxation>> everyRequest = new ArrayList<>();
        private final Function<Set<Relaxation>, Attempt> answering;

        private Asked(Function<Set<Relaxation>, Attempt> answering) {
            this.answering = answering;
        }

        @Override
        public Attempt apply(Set<Relaxation> loosened) {
            everyRequest.add(Set.copyOf(loosened));
            return answering.apply(loosened);
        }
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
}
