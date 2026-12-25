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

class LadderTest {

    private static Outcome.Found found(Outcome outcome) {
        assertThat(outcome).isInstanceOf(Outcome.Found.class);
        return (Outcome.Found) outcome;
    }

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);
    private static final Instant LONG_AGO = MONDAY.minusDays(30)
            .atStartOfDay(SOFIA).toInstant();
    private static final UUID THE_ROOM = UUID.randomUUID();

    @Test
    void nothingIsLoosenedWhenTheStrictSearchAlreadyFindsSomething() {
        Asked asked = new Asked(loosened -> attemptOn(aRoomThatIsFree()));

        Outcome.Found climb = found(Ladder.climb(asked, LONG_AGO));

        assertThat(climb.applied()).isEmpty();
        assertThat(climb.ranking().all()).isNotEmpty();
        assertThat(asked.everyRequest).containsExactly(Set.of());
    }

    @Test
    void theLadderStopsOnTheFirstRungThatBearsFruit() {
        Asked asked = new Asked(loosened -> loosened.contains(Relaxation.LATER_TEACHING_HOURS)
                ? attemptOn(aRoomThatIsFree()) : halvingWhenAsked(aRoomWithNoFreeSlotAtAll(), loosened));

        Outcome.Found climb = found(Ladder.climb(asked, LONG_AGO));

        assertThat(climb.applied()).containsExactlyInAnyOrder(
                Relaxation.LONGER_WINDOW, Relaxation.LATER_TEACHING_HOURS);
        assertThat(climb.ranking().all()).isNotEmpty();
    }

    @Test
    void theRungsAreClimbedInTheOrderTheDesignFixesAndEachKeepsTheOnesBefore() {
        Asked asked = new Asked(loosened -> halvingWhenAsked(aRoomWithNoFreeSlotAtAll(), loosened));

        Ladder.climb(asked, LONG_AGO);

        assertThat(asked.everyRequest).containsExactly(
                Set.of(),
                Set.of(Relaxation.LONGER_WINDOW),
                Set.of(Relaxation.LONGER_WINDOW, Relaxation.LATER_TEACHING_HOURS),
                Set.of(Relaxation.LONGER_WINDOW, Relaxation.LATER_TEACHING_HOURS,
                        Relaxation.LOWER_ATTENDANCE_FLOOR),
                Set.of(Relaxation.LONGER_WINDOW, Relaxation.LATER_TEACHING_HOURS,
                        Relaxation.LOWER_ATTENDANCE_FLOOR,
                        Relaxation.CAPACITY_FOR_THOSE_WHO_CAN_COME),
                Set.of(Relaxation.LONGER_WINDOW, Relaxation.LATER_TEACHING_HOURS,
                        Relaxation.LOWER_ATTENDANCE_FLOOR,
                        Relaxation.CAPACITY_FOR_THOSE_WHO_CAN_COME,
                        Relaxation.ONLY_REQUIRED_FEATURES),
                Set.of(Relaxation.values()));
    }

    @Test
    void generationIsRunAfreshForEveryRungRatherThanOnce() {
        Asked asked = new Asked(loosened -> halvingWhenAsked(aRoomWithNoFreeSlotAtAll(), loosened));

        Ladder.climb(asked, LONG_AGO);

        assertThat(asked.everyRequest).hasSize(Relaxation.values().length + 1);
    }

    @Test
    void everyLooseningThatWasAppliedIsWrittenOnEveryCandidate() {
        Asked asked = new Asked(loosened -> loosened.size() < 3
                ? halvingWhenAsked(aRoomWithNoFreeSlotAtAll(), loosened) : attemptOn(aRoomThatIsFree()));

        Outcome.Found climb = found(Ladder.climb(asked, LONG_AGO));

        assertThat(climb.ranking().all()).isNotEmpty().allSatisfy(offer ->
                assertThat(offer.relaxations()).isEqualTo(climb.applied()));
        assertThat(climb.applied()).hasSize(3);
    }

    @Test
    void anExhaustedLadderSaysWhyRatherThanHandingBackAnEmptyList() {
        Asked asked = new Asked(loosened -> halvingWhenAsked(aRoomWithNoFreeSlotAtAll(), loosened));

        Outcome outcome = Ladder.climb(asked, LONG_AGO);

        assertThat(outcome).isInstanceOfSatisfying(Outcome.NothingFound.class, nothing -> {
            assertThat(nothing.why()).isNotNull();
            assertThat(nothing.everythingTried())
                    .containsExactlyInAnyOrder(Relaxation.values());
        });
    }

    @Test
    void aRoomMissingARequiredFittingIsRefusedHoweverFarDownTheLadder() {
        Asked asked = new Asked(loosened -> attemptOn(
                aRoomThatIsFree(80, Set.of()), Set.of(Feature.LAB)));

        assertThatThrownBy(() -> Ladder.climb(asked, LONG_AGO))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LAB");
    }
    @Test
    void aRoomSmallerThanTheNumberWhoCanComeIsNeverOfferedHoweverFarDownTheLadder() {
        Asked asked = new Asked(loosened -> halvingWhenAsked(aRoomThatIsFree(29, Set.of()), loosened));

        Outcome outcome = Ladder.climb(asked, LONG_AGO);

        assertThat(outcome).isInstanceOf(Outcome.NothingFound.class);
        assertThat(asked.everyRequest).hasSize(Relaxation.values().length + 1);
    }

    @Test
    void aRoomThatSeatsExactlyThoseWhoCanComeIsGoodEnough() {
        Asked asked = new Asked(loosened -> attemptOn(aRoomThatIsFree(30, Set.of())));

        Outcome.Found climb = found(Ladder.climb(asked, LONG_AGO));

        assertThat(climb.ranking().all()).isNotEmpty();
    }

    @Test
    void whatTheClimbHandsOutCannotBeChanged() {
        Outcome.Found climb = found(Ladder.climb(loosened -> attemptOn(aRoomThatIsFree()), LONG_AGO));

        assertThat(climb.applied()).isUnmodifiable();
        assertThat(climb.ranking().all()).isUnmodifiable();
    }

    @Test
    void aRoomTooSmallForEveryoneButBigEnoughForThoseWhoCanComeIsTheWholePointOfR4() {
        Asked twenty = new Asked(loosened -> whenTenCannotCome(aRoomThatIsFree(20, Set.of()), loosened));
        Asked nineteen = new Asked(loosened ->
                whenTenCannotCome(aRoomThatIsFree(19, Set.of()), loosened));

        assertThat(found(Ladder.climb(twenty, LONG_AGO)).ranking().all()).isNotEmpty();
        assertThat(Ladder.climb(nineteen, LONG_AGO))
                .isInstanceOf(Outcome.NothingFound.class);
    }

    @Test
    void aSlotTwoThirdsOfTheClassCanMakeIsOfferedOnlyOnceTheFloorComesDownAtR3() {
        Asked asked = new Asked(loosened ->
                whenSomeCannotCome(10, aRoomThatIsFree(), loosened));

        Outcome.Found climb = found(Ladder.climb(asked, LONG_AGO));

        assertThat(climb.applied()).contains(Relaxation.LOWER_ATTENDANCE_FLOOR)
                .doesNotContain(Relaxation.CAPACITY_FOR_THOSE_WHO_CAN_COME,
                        Relaxation.ONLY_REQUIRED_FEATURES, Relaxation.TWO_HALF_SESSIONS);
        assertThat(climb.ranking().all()).isNotEmpty()
                .allMatch(offer -> offer.tier() == Tier.RECOMMENDED);
    }

    @Test
    void aCompromiseNoRungCanLiftIsStillOfferedRatherThanWithheld() {
        Asked asked = new Asked(loosened ->
                whenSomeCannotCome(25, aRoomThatIsFree(), loosened));

        Outcome.Found climb = found(Ladder.climb(asked, LONG_AGO));

        assertThat(climb.ranking().all()).isNotEmpty()
                .allMatch(offer -> offer.tier() == Tier.COMPROMISE);
        assertThat(climb.applied()).isEmpty();
        assertThat(asked.everyRequest).hasSize(Relaxation.values().length + 1);
    }

    private static Attempt whenTenCannotCome(List<RoomSlots> rooms,
                                             Set<Relaxation> loosened) {
        return whenSomeCannotCome(10, rooms, loosened);
    }

    private static Attempt whenSomeCannotCome(int cannotCome, List<RoomSlots> rooms,
                                              Set<Relaxation> loosened) {
        Duration asked = loosened.contains(Relaxation.TWO_HALF_SESSIONS)
                ? Duration.ofMinutes(45) : Duration.ofMinutes(90);
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        UUID elsewhere = UUID.randomUUID();
        Map<UUID, Set<UUID>> who = new LinkedHashMap<>();
        for (int student = 0; student < 30; student++) {
            who.put(UUID.randomUUID(),
                    student < cannotCome ? Set.of(elsewhere) : Set.<UUID>of());
        }
        return new Attempt(new AvailabilitySnapshot(SOFIA, List.of(MONDAY),
                asked, 30, Set.of(), THE_ROOM, MONDAY.minusDays(7),
                LocalTime.of(10, 0), new long[] { open }, new long[] { open },
                new long[] { SlotGrid.everyHalfHour() }, Map.of(), Map.of(), who,
                Map.of(elsewhere, new long[] { open }), Map.of(),
                TravelTimes.assuming(20), List.of(), rooms), asTheFloorStands(loosened));
    }

    private static SuggestionPolicy asTheFloorStands(Set<Relaxation> loosened) {
        return loosened.contains(Relaxation.LOWER_ATTENDANCE_FLOOR)
                ? balanced(0.60) : balanced();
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

    private static Attempt attemptOn(List<RoomSlots> rooms) {
        return attemptOn(rooms, Set.of());
    }

    private static Attempt halvingWhenAsked(List<RoomSlots> rooms, Set<Relaxation> loosened) {
        return attemptOn(rooms, Set.of(), loosened.contains(Relaxation.TWO_HALF_SESSIONS)
                ? Duration.ofMinutes(45) : Duration.ofMinutes(90));
    }

    private static Attempt attemptOn(List<RoomSlots> rooms, Set<Feature> required) {
        return attemptOn(rooms, required, Duration.ofMinutes(90));
    }

    private static Attempt attemptOn(List<RoomSlots> rooms, Set<Feature> required,
                                     Duration duration) {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        return new Attempt(new AvailabilitySnapshot(SOFIA, List.of(MONDAY),
                duration, 30, required, THE_ROOM, MONDAY.minusDays(7),
                LocalTime.of(10, 0), new long[] { open }, new long[] { open },
                new long[] { SlotGrid.everyHalfHour() }, Map.of(), Map.of(), noStudentClashes(),
                Map.of(), Map.of(), TravelTimes.assuming(20), List.of(), rooms), balanced());
    }

    private static Map<UUID, Set<UUID>> noStudentClashes() {
        Map<UUID, Set<UUID>> who = new LinkedHashMap<>();
        for (int student = 0; student < 30; student++) {
            who.put(UUID.randomUUID(), Set.<UUID>of());
        }
        return who;
    }

    private static List<RoomSlots> aRoomThatIsFree() {
        return aRoomThatIsFree(80, Set.of());
    }

    private static List<RoomSlots> aRoomThatIsFree(int capacity, Set<Feature> features) {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        return List.of(new RoomSlots(THE_ROOM, UUID.randomUUID(), capacity, features,
                new long[] { open }));
    }

    private static List<RoomSlots> aRoomWithNoFreeSlotAtAll() {
        return List.of(new RoomSlots(THE_ROOM, UUID.randomUUID(), 80, Set.<Feature>of(),
                new long[] { 0L }));
    }

    private static SuggestionPolicy balanced() {
        return balanced(0.85);
    }

    private static SuggestionPolicy balanced(double attendanceFloor) {
        Map<Criterion, Double> weights = new EnumMap<>(Criterion.class);
        weights.put(Criterion.ATTENDANCE, 0.32);
        weights.put(Criterion.RECENCY, 0.18);
        weights.put(Criterion.ADJACENCY, 0.14);
        weights.put(Criterion.TIME_OF_DAY, 0.10);
        weights.put(Criterion.ROOM_FIT, 0.08);
        weights.put(Criterion.INSTRUCTOR_PREFERENCE, 0.08);
        weights.put(Criterion.LOAD_BALANCE, 0.06);
        weights.put(Criterion.TRAVEL, 0.04);
        return new SuggestionPolicy(1, Preset.BALANCED, weights, attendanceFloor, 6.0);
    }
}
