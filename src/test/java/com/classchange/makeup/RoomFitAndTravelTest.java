package com.classchange.makeup;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.Feature;
import com.classchange.availability.GroupSession;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.TravelTimes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RoomFitAndTravelTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate THE_DAY = LocalDate.of(2026, 4, 20);
    private static final Duration NINETY_MINUTES = Duration.ofMinutes(90);
    private static final double PRECISELY = 1e-9;
    private static final UUID NORTH = UUID.randomUUID();
    private static final UUID SOUTH = UUID.randomUUID();
    private static final UUID THE_ROOM = UUID.randomUUID();
    private static final int STARTS = 12;
    private static final int ENDS = 18;

    @Test
    void aRoomFilledToSixtyPercentOrMoreFitsAsWellAsItCan() {
        assertThat(SubScores.roomFit(aRoom(30, 50).build(), inTheRoom()))
                .isCloseTo(1.0, within(PRECISELY));
        assertThat(SubScores.roomFit(aRoom(30, 30).build(), inTheRoom()))
                .isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void aRoomLessThanHalfFullScoresBetweenTheTwoMarks() {
        assertThat(SubScores.roomFit(aRoom(27, 60).build(), inTheRoom()))
                .isCloseTo(0.65, within(PRECISELY));
    }

    @Test
    void atTheSparseMarkItIsStillWorthThreeTenths() {
        assertThat(SubScores.roomFit(aRoom(30, 100).build(), inTheRoom()))
                .isCloseTo(0.3, within(PRECISELY));
    }

    @Test
    void oneStudentBelowTheSparseMarkItFallsOffACliffToATenth() {
        assertThat(SubScores.roomFit(aRoom(29, 100).build(), inTheRoom()))
                .isCloseTo(0.1, within(PRECISELY));
    }

    @Test
    void theRoomTheClassAlreadyHadIsWorthABonus() {
        AvailabilitySnapshot moved = aRoom(27, 60).build();
        AvailabilitySnapshot staying = aRoom(27, 60).originallyHere().build();

        assertThat(SubScores.roomFit(moved, inTheRoom())).isCloseTo(0.65, within(PRECISELY));
        assertThat(SubScores.roomFit(staying, inTheRoom())).isCloseTo(0.8, within(PRECISELY));
    }

    @Test
    void aRoomInTheSameBuildingAsTheClassNextDoorIsWorthABonus() {
        AvailabilitySnapshot far = aRoom(27, 60).withNeighbour(SOUTH, 10, 11).build();
        AvailabilitySnapshot near = aRoom(27, 60).withNeighbour(NORTH, 10, 11).build();

        assertThat(SubScores.roomFit(far, inTheRoom())).isCloseTo(0.65, within(PRECISELY));
        assertThat(SubScores.roomFit(near, inTheRoom())).isCloseTo(0.75, within(PRECISELY));
    }

    @Test
    void theBonusesTogetherCannotPushTheFitAboveOne() {
        AvailabilitySnapshot best = aRoom(30, 40).originallyHere()
                .withNeighbour(NORTH, 10, 11).build();

        assertThat(SubScores.roomFit(best, inTheRoom())).isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void roomFitNeverLeavesTheUnitRangeAndTellsTheRoomsApart() {
        Set<Double> seen = new LinkedHashSet<>();
        for (int capacity = 30; capacity <= 200; capacity += 10) {
            double score = SubScores.roomFit(aRoom(30, capacity).build(), inTheRoom());
            assertThat(score).as("capacity %d", capacity).isBetween(0.0, 1.0);
            seen.add(score);
        }

        assertThat(seen).hasSizeGreaterThan(3).contains(1.0, 0.1);
    }

    @Test
    void withNoClassEitherSideThereIsNoWalkToWorryAbout() {
        assertThat(SubScores.travel(aRoom(30, 50).build(), inTheRoom()))
                .isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void tooLittleTimeToWalkToAnotherBuildingCostsFourTenths() {
        AvailabilitySnapshot tight = aRoom(30, 50)
                .withNeighbour(SOUTH, 10, STARTS - 1)
                .walk(SOUTH, NORTH, 20)
                .build();

        assertThat(SubScores.travel(tight, inTheRoom())).isCloseTo(0.6, within(PRECISELY));
    }

    @Test
    void enoughTimeToWalkCostsNothing() {
        AvailabilitySnapshot roomy = aRoom(30, 50)
                .withNeighbour(SOUTH, 8, STARTS - 2)
                .walk(SOUTH, NORTH, 20)
                .build();

        assertThat(SubScores.travel(roomy, inTheRoom())).isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void exactlyEnoughTimeToWalkIsEnough() {
        AvailabilitySnapshot justEnough = aRoom(30, 50)
                .withNeighbour(SOUTH, 8, STARTS - 2)
                .walk(SOUTH, NORTH, 30)
                .build();
        AvailabilitySnapshot aMinuteShort = aRoom(30, 50)
                .withNeighbour(SOUTH, 8, STARTS - 2)
                .walk(SOUTH, NORTH, 31)
                .build();

        assertThat(SubScores.travel(justEnough, inTheRoom())).isCloseTo(1.0, within(PRECISELY));
        assertThat(SubScores.travel(aMinuteShort, inTheRoom())).isCloseTo(0.6, within(PRECISELY));
    }

    @Test
    void stayingInTheSameBuildingIsFreeHoweverTightTheChange() {
        AvailabilitySnapshot nextDoor = aRoom(30, 50)
                .withNeighbour(NORTH, 8, STARTS)
                .build();

        assertThat(SubScores.travel(nextDoor, inTheRoom())).isCloseTo(1.0, within(PRECISELY));
    }

    @Test
    void aTightChangeOnBothSidesIsPaidForTwice() {
        AvailabilitySnapshot squeezed = aRoom(30, 50)
                .withNeighbour(SOUTH, 10, STARTS - 1)
                .withNeighbour(SOUTH, ENDS + 1, ENDS + 3)
                .walk(SOUTH, NORTH, 20)
                .walk(NORTH, SOUTH, 20)
                .build();

        assertThat(SubScores.travel(squeezed, inTheRoom())).isCloseTo(0.2, within(PRECISELY));
    }

    @Test
    void aRouteNobodyHasMeasuredCostsTheConfiguredGuessRatherThanNothing() {
        AvailabilitySnapshot unmeasured = aRoom(30, 50)
                .withNeighbour(SOUTH, 10, STARTS - 1)
                .build();

        assertThat(SubScores.travel(unmeasured, inTheRoom())).isCloseTo(0.6, within(PRECISELY));
    }

    @Test
    void theBiggerCohortDecidesWhatTheWalkCosts() {
        UUID crowd = UUID.randomUUID();
        UUID few = UUID.randomUUID();
        AvailabilitySnapshot mixed = aRoom(30, 50)
                .group(crowd, 200, new GroupSession(0, 10, STARTS - 1, SOUTH))
                .group(few, 20)
                .walk(SOUTH, NORTH, 20)
                .build();

        double weighted = SubScores.travel(mixed, inTheRoom());

        assertThat(weighted).isCloseTo((200 * 0.6 + 20 * 1.0) / 220, within(PRECISELY));
        assertThat(weighted).isNotCloseTo((0.6 + 1.0) / 2, within(0.01));
    }

    @Test
    void travelNeverLeavesTheUnitRangeAndTellsTheGapsApart() {
        Set<Double> seen = new LinkedHashSet<>();
        for (int endsAt = 4; endsAt <= STARTS; endsAt++) {
            AvailabilitySnapshot snapshot = aRoom(30, 50)
                    .withNeighbour(SOUTH, endsAt - 2, endsAt)
                    .walk(SOUTH, NORTH, 30)
                    .build();
            double score = SubScores.travel(snapshot, inTheRoom());
            assertThat(score).as("neighbour ending at slot %d", endsAt).isBetween(0.0, 1.0);
            seen.add(score);
        }

        assertThat(seen).containsExactlyInAnyOrder(1.0, 0.6);
    }

    private static Candidate inTheRoom() {
        return new Candidate(THE_DAY, STARTS, THE_ROOM);
    }

    private static Fixture aRoom(int headcount, int capacity) {
        return new Fixture(headcount, capacity);
    }

    private static final class Fixture {

        private final int headcount;
        private final int capacity;
        private final Map<UUID, List<GroupSession>> sessions = new LinkedHashMap<>();
        private final Map<UUID, Integer> sizes = new LinkedHashMap<>();
        private final Map<UUID, Map<UUID, Integer>> walks = new LinkedHashMap<>();
        private final UUID theOnlyGroup = UUID.randomUUID();
        private UUID originalRoom = UUID.randomUUID();

        private Fixture(int headcount, int capacity) {
            this.headcount = headcount;
            this.capacity = capacity;
        }

        private Fixture originallyHere() {
            originalRoom = THE_ROOM;
            return this;
        }

        private Fixture withNeighbour(UUID building, int fromSlot, int toSlot) {
            sessions.computeIfAbsent(theOnlyGroup, group -> new ArrayList<>())
                    .add(new GroupSession(0, fromSlot, toSlot, building));
            sizes.put(theOnlyGroup, headcount);
            return this;
        }

        private Fixture group(UUID id, int size, GroupSession... held) {
            sessions.put(id, List.of(held));
            sizes.put(id, size);
            return this;
        }

        private Fixture walk(UUID from, UUID to, int minutes) {
            walks.computeIfAbsent(from, building -> new LinkedHashMap<>()).put(to, minutes);
            return this;
        }

        private AvailabilitySnapshot build() {
            if (sizes.isEmpty()) {
                sizes.put(theOnlyGroup, headcount);
                sessions.put(theOnlyGroup, List.of());
            }
            long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
            Map<UUID, long[]> free = new LinkedHashMap<>();
            sizes.keySet().forEach(group -> free.put(group, new long[] { open }));
            sessions.keySet().forEach(group -> sizes.putIfAbsent(group, headcount));
            List<RoomSlots> rooms = List.of(new RoomSlots(THE_ROOM, NORTH, capacity,
                    Set.<Feature>of(), new long[] { open }));
            return new AvailabilitySnapshot(SOFIA, List.of(THE_DAY), NINETY_MINUTES, headcount,
                    Set.of(), originalRoom, THE_DAY.minusDays(7), LocalTime.of(10, 0),
                    new long[] { open }, new long[] { open },
                    new long[] { SlotGrid.everyHalfHour() }, free, sizes, Map.of(), Map.of(),
                    sessions, new TravelTimes(walks, 20), List.of(), rooms);
        }
    }
}
