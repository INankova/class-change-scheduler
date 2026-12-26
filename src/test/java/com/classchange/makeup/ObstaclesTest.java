package com.classchange.makeup;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.DailyLoad;
import com.classchange.availability.Feature;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.TravelTimes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ObstaclesTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);
    private static final Instant LONG_AGO = MONDAY.minusDays(60)
            .atStartOfDay(SOFIA).toInstant();
    private static final UUID THE_ROOM = UUID.randomUUID();
    private static final UUID ANOTHER_ROOM = UUID.randomUUID();
    private static final UUID THE_GROUP = UUID.randomUUID();
    private static final long OPEN = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
    private static final long SHUT = 0L;

    @Test
    void theLimitingFactorIsWhicheverConstraintFreesTheMostSlots() {
        AvailabilitySnapshot everyRoomBooked = snapshot(OPEN, OPEN, rooms(SHUT, SHUT));

        Why why = Obstacles.limitingFactor(everyRoomBooked, LONG_AGO);

        assertThat(why).isInstanceOfSatisfying(Why.OneThing.class, oneThing -> {
            assertThat(oneThing.blocker()).isEqualTo(Blocker.ROOM);
            assertThat(oneThing.slotsItWouldFree()).isPositive();
        });
    }

    @Test
    void theInstructorsOwnDiaryCanBeTheLimitingFactorJustAsARoomCan() {
        AvailabilitySnapshot teachingAllDay = snapshot(SHUT, OPEN, rooms(OPEN, OPEN));

        Why why = Obstacles.limitingFactor(teachingAllDay, LONG_AGO);

        assertThat(why).isInstanceOfSatisfying(Why.OneThing.class, oneThing ->
                assertThat(oneThing.blocker()).isEqualTo(Blocker.INSTRUCTOR));
    }

    @Test
    void theOneThatFreesMoreWinsOverTheOneThatFreesLessRatherThanTheFirstToFreeAny() {
        long theAfternoon = SlotGrid.between(LocalTime.of(12, 0), LocalTime.of(18, 0));
        long theMorning = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(10, 0));
        AvailabilitySnapshot bothInTheWay =
                snapshot(theAfternoon, OPEN, rooms(theMorning, theMorning));

        assertThat(SlotFinder.find(bothInTheWay, LONG_AGO, Set.of())).isEmpty();
        assertThat(SlotFinder.find(bothInTheWay, LONG_AGO, Set.of(Blocker.INSTRUCTOR)))
                .as("the instructor is in the way too, and comes first in the enum")
                .isNotEmpty();

        Why why = Obstacles.limitingFactor(bothInTheWay, LONG_AGO);

        assertThat(why).isInstanceOfSatisfying(Why.OneThing.class, oneThing -> {
            assertThat(oneThing.blocker()).isEqualTo(Blocker.ROOM);
            assertThat(oneThing.slotsItWouldFree()).isGreaterThan(
                    SlotFinder.find(bothInTheWay, LONG_AGO, Set.of(Blocker.INSTRUCTOR)).size());
        });
    }

    @Test
    void anEmptyRankingCannotBeDressedUpAsAFinding() {
        assertThatThrownBy(() -> new Outcome.Found(new Ranking(List.of(), List.of()), Set.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("say why");
    }

    @Test
    void whenNoSingleConstraintFreesAnythingSeveralAreNamedRatherThanOnePickedAtRandom() {
        AvailabilitySnapshot shutAndBooked = snapshot(SHUT, OPEN, rooms(SHUT, SHUT));

        Why why = Obstacles.limitingFactor(shutAndBooked, LONG_AGO);

        assertThat(why).isInstanceOfSatisfying(Why.SeveralThings.class, several ->
                assertThat(several.eachBlockingEverything())
                        .contains(Blocker.INSTRUCTOR, Blocker.ROOM));
    }

    @Test
    void aBlockerThatFreesNothingOnItsOwnIsNotAllowedToPoseAsTheLimitingFactor() {
        assertThatThrownBy(() -> new Why.OneThing(Blocker.ROOM, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ROOM");
    }

    @Test
    void oneThingIsNotSeveralThings() {
        assertThatThrownBy(() -> new Why.SeveralThings(Set.of(Blocker.ROOM)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aBusyRoomNamesTheRoomsAndNotMerelyItsKind() {
        AvailabilitySnapshot everyRoomBooked = snapshot(OPEN, OPEN, rooms(SHUT, SHUT));
        Candidate tenOClock = new Candidate(MONDAY, SlotGrid.slotOf(LocalTime.of(10, 0)),
                THE_ROOM);

        List<Obstacle> inTheWay = Obstacles.inTheWayOf(everyRoomBooked, tenOClock, LONG_AGO);

        assertThat(inTheWay).singleElement().satisfies(obstacle -> {
            assertThat(obstacle.kind()).isEqualTo(Blocker.ROOM);
            assertThat(obstacle.what()).containsExactlyInAnyOrder(THE_ROOM, ANOTHER_ROOM);
        });
    }

    @Test
    void aBusyGroupNamesTheGroupAndNotMerelyItsKind() {
        AvailabilitySnapshot theGroupIsInALecture = withGroup(SHUT);
        Candidate tenOClock = new Candidate(MONDAY, SlotGrid.slotOf(LocalTime.of(10, 0)),
                THE_ROOM);

        List<Obstacle> inTheWay = Obstacles.inTheWayOf(theGroupIsInALecture, tenOClock, LONG_AGO);

        assertThat(inTheWay).singleElement().satisfies(obstacle -> {
            assertThat(obstacle.kind()).isEqualTo(Blocker.GROUPS);
            assertThat(obstacle.what()).containsExactly(THE_GROUP);
        });
    }

    @Test
    void aRoomThatIsFreeForPartOfTheSessionIsStillInTheWay() {
        long untilHalfPast = SlotGrid.between(LocalTime.of(10, 0), LocalTime.of(10, 30));
        AvailabilitySnapshot halfARoom = snapshot(OPEN, OPEN, rooms(untilHalfPast, SHUT));
        Candidate tenOClock = new Candidate(MONDAY, SlotGrid.slotOf(LocalTime.of(10, 0)),
                THE_ROOM);

        assertThat(Obstacles.inTheWayOf(halfARoom, tenOClock, LONG_AGO))
                .singleElement()
                .satisfies(obstacle -> assertThat(obstacle.kind()).isEqualTo(Blocker.ROOM));
    }

    @Test
    void aSlotInsideTheNoticePeriodSaysSoRatherThanGoingMissing() {
        AvailabilitySnapshot open = snapshot(OPEN, OPEN, rooms(OPEN, OPEN));
        Candidate tenOClock = new Candidate(MONDAY, SlotGrid.slotOf(LocalTime.of(10, 0)),
                THE_ROOM);

        List<Obstacle> inTheWay = Obstacles.inTheWayOf(open, tenOClock,
                MONDAY.plusDays(1).atStartOfDay(SOFIA).toInstant());

        assertThat(inTheWay).extracting(Obstacle::kind).containsExactly(Blocker.NOTICE);
    }

    @Test
    void aSlotThatNothingBlocksIsNoObstacleAtAll() {
        AvailabilitySnapshot open = snapshot(OPEN, OPEN, rooms(OPEN, OPEN));
        Candidate tenOClock = new Candidate(MONDAY, SlotGrid.slotOf(LocalTime.of(10, 0)),
                THE_ROOM);

        assertThat(Obstacles.inTheWayOf(open, tenOClock, LONG_AGO)).isEmpty();
    }

    @Test
    void theNearMissesAreTheThreeClosestAndNotTheFirstThreeOfTheDay() {
        AvailabilitySnapshot oneSlotIsAlmostThere = oneSlotBlockedByOneThing();

        List<NearMiss> nearMisses = Obstacles.nearMisses(oneSlotIsAlmostThere, LONG_AGO);

        assertThat(nearMisses).hasSize(3);
        assertThat(nearMisses.getFirst().blockedBy()).hasSize(1);
        assertThat(nearMisses).extracting(miss -> miss.blockedBy().size()).isSorted();
    }

    @Test
    void everyNearMissCarriesAtLeastOneObstacleBecauseOtherwiseItWouldBeACandidate() {
        assertThatThrownBy(() -> new NearMiss(MONDAY, 40, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whenNoRoomQualifiesAtAllTheObstacleIsTheRoomWithNothingLeftToName() {
        AvailabilitySnapshot noRoomQualifies = snapshot(OPEN, OPEN, List.of());

        assertThat(Obstacles.nearMisses(noRoomQualifies, LONG_AGO)).isNotEmpty()
                .allSatisfy(miss -> assertThat(miss.blockedBy()).singleElement()
                        .satisfies(obstacle -> {
                            assertThat(obstacle.kind()).isEqualTo(Blocker.ROOM);
                            assertThat(obstacle.what()).isEmpty();
                        }));
        assertThat(Obstacles.limitingFactor(noRoomQualifies, LONG_AGO))
                .isInstanceOfSatisfying(Why.OneThing.class, oneThing ->
                        assertThat(oneThing.blocker()).isEqualTo(Blocker.ROOM));
    }

    @Test
    void aTimetableWithNothingInTheWayInventsNoNearMisses() {
        AvailabilitySnapshot open = snapshot(OPEN, OPEN, rooms(OPEN, OPEN));

        assertThat(Obstacles.nearMisses(open, LONG_AGO)).isEmpty();
    }

    @Test
    void theSameTimetableNamesTheSameNearMissesEveryTime() {
        AvailabilitySnapshot snapshot = oneSlotBlockedByOneThing();

        assertThat(Obstacles.nearMisses(snapshot, LONG_AGO))
                .isEqualTo(Obstacles.nearMisses(snapshot, LONG_AGO));
    }

    @Test
    void aDayTheInstructorHasNoHoursLeftOnIsNamedAsWhatIsInTheWay() {
        AvailabilitySnapshot full = withDailyLoad(new DailyLoad(new int[] { 24 }, 24));

        List<Obstacle> inTheWay = Obstacles.inTheWayOf(full,
                new Candidate(MONDAY, SlotGrid.slotOf(LocalTime.of(10, 0)), THE_ROOM), LONG_AGO);

        assertThat(inTheWay).extracting(Obstacle::kind).containsExactly(Blocker.DAY_FULL);
    }

    @Test
    void aDayWithHoursLeftOnItIsNotInTheWay() {
        AvailabilitySnapshot room = withDailyLoad(new DailyLoad(new int[] { 20 }, 24));

        List<Obstacle> inTheWay = Obstacles.inTheWayOf(room,
                new Candidate(MONDAY, SlotGrid.slotOf(LocalTime.of(10, 0)), THE_ROOM), LONG_AGO);

        assertThat(inTheWay).isEmpty();
    }

    @Test
    void aFullDayIsNamedAmongTheThingsThatBlockEverything() {
        AvailabilitySnapshot full = withDailyLoad(new DailyLoad(new int[] { 24 }, 24));

        Why why = Obstacles.limitingFactor(full, LONG_AGO);

        assertThat(why).isInstanceOfSatisfying(Why.OneThing.class, oneThing ->
                assertThat(oneThing.blocker()).isEqualTo(Blocker.DAY_FULL));
    }

    private static AvailabilitySnapshot withDailyLoad(DailyLoad load) {
        return new AvailabilitySnapshot(SOFIA, List.of(MONDAY), Duration.ofMinutes(60), 30,
                Set.of(), THE_ROOM, MONDAY.minusDays(7), LocalTime.of(10, 0),
                new long[] { OPEN }, new long[] { OPEN },
                new long[] { SlotGrid.everyHalfHour() }, Map.of(), Map.of(), noClashes(),
                Map.of(), Map.of(), TravelTimes.assuming(20), List.of(), rooms(OPEN, OPEN), load);
    }

    private static AvailabilitySnapshot oneSlotBlockedByOneThing() {
        long onlyTenToEleven = SlotGrid.between(LocalTime.of(10, 0), LocalTime.of(11, 0));
        return new AvailabilitySnapshot(SOFIA, List.of(MONDAY), Duration.ofMinutes(60), 30,
                Set.of(), THE_ROOM, MONDAY.minusDays(7), LocalTime.of(10, 0),
                new long[] { onlyTenToEleven }, new long[] { OPEN },
                new long[] { SlotGrid.everyHalfHour() }, Map.of(), Map.of(), noClashes(),
                Map.of(), Map.of(), TravelTimes.assuming(20), List.of(), rooms(SHUT, SHUT));
    }

    private static AvailabilitySnapshot withGroup(long groupFree) {
        return new AvailabilitySnapshot(SOFIA, List.of(MONDAY), Duration.ofMinutes(60), 30,
                Set.of(), THE_ROOM, MONDAY.minusDays(7), LocalTime.of(10, 0),
                new long[] { OPEN }, new long[] { OPEN },
                new long[] { SlotGrid.everyHalfHour() },
                Map.of(THE_GROUP, new long[] { groupFree }), Map.of(THE_GROUP, 30),
                noClashes(), Map.of(), Map.of(), TravelTimes.assuming(20), List.of(),
                rooms(OPEN, OPEN));
    }

    private static AvailabilitySnapshot snapshot(long instructorFree, long calendarOpen,
                                                 List<RoomSlots> rooms) {
        return new AvailabilitySnapshot(SOFIA, List.of(MONDAY), Duration.ofMinutes(60), 30,
                Set.of(), THE_ROOM, MONDAY.minusDays(7), LocalTime.of(10, 0),
                new long[] { instructorFree }, new long[] { calendarOpen },
                new long[] { SlotGrid.everyHalfHour() }, Map.of(), Map.of(), noClashes(),
                Map.of(), Map.of(), TravelTimes.assuming(20), List.of(), rooms);
    }

    private static List<RoomSlots> rooms(long first, long second) {
        return List.of(
                new RoomSlots(THE_ROOM, UUID.randomUUID(), 40, Set.<Feature>of(),
                        new long[] { first }),
                new RoomSlots(ANOTHER_ROOM, UUID.randomUUID(), 60, Set.<Feature>of(),
                        new long[] { second }));
    }

    private static Map<UUID, Set<UUID>> noClashes() {
        Map<UUID, Set<UUID>> who = new LinkedHashMap<>();
        for (int student = 0; student < 30; student++) {
            who.put(UUID.randomUUID(), Set.<UUID>of());
        }
        return who;
    }
}
