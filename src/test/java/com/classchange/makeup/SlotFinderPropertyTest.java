package com.classchange.makeup;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.DailyLoad;
import com.classchange.availability.Feature;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.TravelTimes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

class SlotFinderPropertyTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);
    private static final Instant LONG_AGO = ZonedDateTime.of(MONDAY.minusDays(30),
            SlotGrid.timeOf(0), SOFIA).toInstant();
    private static final int SEEDS = 300;

    @Test
    void whatTheFinderOffersIsExactlyWhatTheConstraintsAllow() {
        for (int seed = 0; seed < SEEDS; seed++) {
            AvailabilitySnapshot snapshot = generate(seed);
            String complaint = firstComplaintAbout(snapshot, LONG_AGO);
            if (complaint != null) {
                fail(report(seed, snapshot, LONG_AGO, complaint));
            }
        }
    }

    @Test
    void theOfferedRoomIsAlwaysTheTightestFreeOne() {
        for (int seed = 0; seed < SEEDS; seed++) {
            AvailabilitySnapshot snapshot = generate(seed);
            for (Candidate candidate : SlotFinder.find(snapshot, LONG_AGO)) {
                int day = snapshot.days().indexOf(candidate.date());
                Integer tightest = freeRoomsAt(snapshot, day, candidate.startSlot()).stream()
                        .map(RoomSlots::capacity).min(Comparator.naturalOrder()).orElse(null);
                RoomSlots offered = roomOf(snapshot, candidate.roomId());

                assertThat(offered).as("seed %d offered an unknown room", seed).isNotNull();
                assertThat(offered.capacity())
                        .as("seed %d offered %d seats at slot %d where %d would do",
                                seed, offered.capacity(), candidate.startSlot(), tightest)
                        .isEqualTo(tightest);
            }
        }
    }

    @Test
    void aDeadlineInsideTheWindowOnlyEverRemovesStarts() {
        for (int seed = 0; seed < SEEDS; seed++) {
            AvailabilitySnapshot snapshot = generate(seed);
            Instant noon = ZonedDateTime.of(snapshot.days().getFirst(),
                    SlotGrid.timeOf(30), snapshot.campusZone()).toInstant();

            List<Candidate> everything = SlotFinder.find(snapshot, LONG_AGO);
            List<Candidate> afterNoon = SlotFinder.find(snapshot, noon);
            String complaint = firstComplaintAbout(snapshot, noon);

            if (complaint != null) {
                fail(report(seed, snapshot, noon, complaint));
            }
            assertThat(everything).as("seed %d", seed).containsAll(afterNoon);
        }
    }

    @Test
    void theGeneratorReachesTheShapesTheArithmeticCanBreakOn() {
        int emptyDays = 0;
        int fullDays = 0;
        int exactlyOneRun = 0;
        int runOfExactlyTheDuration = 0;
        int noCandidatesAtAll = 0;
        int daysTheCeilingCloses = 0;

        for (int seed = 0; seed < SEEDS; seed++) {
            AvailabilitySnapshot snapshot = generate(seed);
            int slots = SlotGrid.slotsFor(snapshot.sessionDuration());
            for (int day = 0; day < snapshot.days().size(); day++) {
                long free = everythingFreeOn(snapshot, day);
                if (free == 0L) {
                    emptyDays++;
                } else if (free == snapshot.calendarOpen()[day]) {
                    fullDays++;
                }
                List<int[]> runs = runsIn(free);
                if (runs.size() == 1) {
                    exactlyOneRun++;
                }
                if (runs.stream().anyMatch(run -> run[1] == slots)) {
                    runOfExactlyTheDuration++;
                }
                if (free != 0L && !snapshot.dailyLoad().roomFor(day, slots)) {
                    daysTheCeilingCloses++;
                }
            }
            if (SlotFinder.find(snapshot, LONG_AGO).isEmpty()) {
                noCandidatesAtAll++;
            }
        }

        assertThat(emptyDays).as("days with nothing free").isPositive();
        assertThat(fullDays).as("days with nothing booked").isPositive();
        assertThat(exactlyOneRun).as("days with a single free stretch").isPositive();
        assertThat(runOfExactlyTheDuration).as("stretches exactly as long as the session")
                .isPositive();
        assertThat(noCandidatesAtAll).as("snapshots with no candidate at all").isPositive();
        assertThat(noCandidatesAtAll).as("snapshots with no candidate at all").isLessThan(SEEDS);
        assertThat(daysTheCeilingCloses).as("free days the daily ceiling closes").isPositive();
    }

    private static String firstComplaintAbout(AvailabilitySnapshot snapshot, Instant notBefore) {
        Map<LocalDate, List<Integer>> offered = new TreeMap<>();
        for (Candidate candidate : SlotFinder.find(snapshot, notBefore)) {
            offered.computeIfAbsent(candidate.date(), day -> new ArrayList<>())
                    .add(candidate.startSlot());
        }
        Map<LocalDate, List<Integer>> allowed = allowedStarts(snapshot, notBefore);

        for (Map.Entry<LocalDate, List<Integer>> day : allowed.entrySet()) {
            List<Integer> mine = offered.getOrDefault(day.getKey(), List.of());
            for (int start : day.getValue()) {
                if (!mine.contains(start)) {
                    return "allowed but not offered: " + day.getKey() + " slot " + start;
                }
            }
        }
        for (Map.Entry<LocalDate, List<Integer>> day : offered.entrySet()) {
            List<Integer> legal = allowed.getOrDefault(day.getKey(), List.of());
            for (int start : day.getValue()) {
                if (!legal.contains(start)) {
                    return "offered but not allowed: " + day.getKey() + " slot " + start;
                }
            }
        }
        return null;
    }

    private static Map<LocalDate, List<Integer>> allowedStarts(AvailabilitySnapshot snapshot,
                                                               Instant notBefore) {
        int slots = SlotGrid.slotsFor(snapshot.sessionDuration());
        Map<LocalDate, List<Integer>> allowed = new TreeMap<>();
        for (int day = 0; day < snapshot.days().size(); day++) {
            List<Integer> starts = new ArrayList<>();
            for (int start = 0; start + slots <= SlotGrid.SLOTS_PER_DAY; start++) {
                if (isAllowed(snapshot, day, start, slots, notBefore)) {
                    starts.add(start);
                }
            }
            if (!starts.isEmpty()) {
                allowed.put(snapshot.days().get(day), starts);
            }
        }
        return allowed;
    }

    private static boolean isAllowed(AvailabilitySnapshot snapshot, int day, int start, int slots,
                                     Instant notBefore) {
        if (!isSet(snapshot.periodStarts()[day], start)) {
            return false;
        }
        int[] taught = snapshot.dailyLoad().taughtSlots();
        int ceiling = snapshot.dailyLoad().ceilingSlots();
        if (ceiling > 0 && day < taught.length && taught[day] + slots > ceiling) {
            return false;
        }
        Instant begins = ZonedDateTime
                .of(snapshot.days().get(day), SlotGrid.timeOf(start), snapshot.campusZone())
                .toInstant();
        if (begins.isBefore(notBefore)) {
            return false;
        }
        for (int slot = start; slot < start + slots; slot++) {
            if (!isSet(snapshot.calendarOpen()[day], slot)
                    || !isSet(snapshot.instructorFree()[day], slot)) {
                return false;
            }
            for (long[] group : snapshot.groupFree().values()) {
                if (!isSet(group[day], slot)) {
                    return false;
                }
            }
        }
        return !freeRoomsAt(snapshot, day, start).isEmpty();
    }

    private static List<RoomSlots> freeRoomsAt(AvailabilitySnapshot snapshot, int day, int start) {
        int slots = SlotGrid.slotsFor(snapshot.sessionDuration());
        List<RoomSlots> free = new ArrayList<>();
        for (RoomSlots room : snapshot.eligibleRooms()) {
            boolean clear = true;
            for (int slot = start; slot < start + slots && clear; slot++) {
                clear = slot < SlotGrid.SLOTS_PER_DAY && isSet(room.free()[day], slot);
            }
            if (clear) {
                free.add(room);
            }
        }
        return free;
    }

    private static boolean isSet(long mask, int slot) {
        return slot >= 0 && slot < SlotGrid.SLOTS_PER_DAY && (mask & (1L << slot)) != 0;
    }

    private static long everythingFreeOn(AvailabilitySnapshot snapshot, int day) {
        long free = snapshot.calendarOpen()[day] & snapshot.instructorFree()[day];
        for (long[] group : snapshot.groupFree().values()) {
            free &= group[day];
        }
        return free;
    }

    private static List<int[]> runsIn(long mask) {
        List<int[]> runs = new ArrayList<>();
        int start = -1;
        for (int slot = 0; slot <= SlotGrid.SLOTS_PER_DAY; slot++) {
            boolean set = isSet(mask, slot);
            if (set && start < 0) {
                start = slot;
            } else if (!set && start >= 0) {
                runs.add(new int[] { start, slot - start });
                start = -1;
            }
        }
        return runs;
    }

    private static RoomSlots roomOf(AvailabilitySnapshot snapshot, UUID roomId) {
        return snapshot.eligibleRooms().stream()
                .filter(room -> room.roomId().equals(roomId))
                .findFirst()
                .orElse(null);
    }

    private static String report(int seed, AvailabilitySnapshot snapshot, Instant notBefore,
                                 String complaint) {
        AvailabilitySnapshot smallest = shrink(snapshot, notBefore);
        return "seed " + seed + ": " + complaint + System.lineSeparator()
                + "smallest snapshot that still disagrees:" + System.lineSeparator()
                + describe(smallest, notBefore);
    }

    private static AvailabilitySnapshot shrink(AvailabilitySnapshot snapshot, Instant notBefore) {
        AvailabilitySnapshot smallest = snapshot;
        boolean shrank = true;
        while (shrank) {
            shrank = false;
            for (AvailabilitySnapshot smaller : simplificationsOf(smallest)) {
                if (firstComplaintAbout(smaller, notBefore) != null) {
                    smallest = smaller;
                    shrank = true;
                    break;
                }
            }
        }
        return smallest;
    }

    private static List<AvailabilitySnapshot> simplificationsOf(AvailabilitySnapshot snapshot) {
        List<AvailabilitySnapshot> smaller = new ArrayList<>();
        for (int day = 0; day < snapshot.days().size() && snapshot.days().size() > 1; day++) {
            smaller.add(withoutDay(snapshot, day));
        }
        for (int room = 0; room < snapshot.eligibleRooms().size(); room++) {
            smaller.add(withoutRoom(snapshot, room));
        }
        for (UUID group : snapshot.groupFree().keySet()) {
            smaller.add(withoutGroup(snapshot, group));
        }
        return smaller;
    }

    private static AvailabilitySnapshot withoutDay(AvailabilitySnapshot snapshot, int dropped) {
        int days = snapshot.days().size() - 1;
        List<LocalDate> kept = new ArrayList<>(snapshot.days());
        kept.remove(dropped);
        Map<UUID, long[]> groups = new LinkedHashMap<>();
        snapshot.groupFree().forEach((id, free) -> groups.put(id, without(free, dropped)));
        List<RoomSlots> rooms = new ArrayList<>();
        for (RoomSlots room : snapshot.eligibleRooms()) {
            rooms.add(new RoomSlots(room.roomId(), room.buildingId(), room.capacity(),
                    room.features(), without(room.free(), dropped)));
        }
        return rebuilt(snapshot, kept, without(snapshot.instructorFree(), dropped),
                without(snapshot.calendarOpen(), dropped),
                without(snapshot.periodStarts(), dropped), groups, rooms, days,
                withoutDay(snapshot.dailyLoad(), dropped));
    }

    private static AvailabilitySnapshot withoutRoom(AvailabilitySnapshot snapshot, int dropped) {
        List<RoomSlots> rooms = new ArrayList<>(snapshot.eligibleRooms());
        rooms.remove(dropped);
        return rebuilt(snapshot, snapshot.days(), snapshot.instructorFree(),
                snapshot.calendarOpen(), snapshot.periodStarts(), snapshot.groupFree(), rooms,
                snapshot.days().size(), snapshot.dailyLoad());
    }

    private static AvailabilitySnapshot withoutGroup(AvailabilitySnapshot snapshot, UUID dropped) {
        Map<UUID, long[]> groups = new LinkedHashMap<>(snapshot.groupFree());
        groups.remove(dropped);
        return rebuilt(snapshot, snapshot.days(), snapshot.instructorFree(),
                snapshot.calendarOpen(), snapshot.periodStarts(), groups,
                snapshot.eligibleRooms(), snapshot.days().size(), snapshot.dailyLoad());
    }

    private static AvailabilitySnapshot rebuilt(AvailabilitySnapshot from, List<LocalDate> days,
                                                long[] instructorFree, long[] calendarOpen,
                                                long[] periodStarts, Map<UUID, long[]> groupFree,
                                                List<RoomSlots> rooms, int dayCount,
                                                DailyLoad load) {
        Map<UUID, Integer> sizes = new LinkedHashMap<>();
        groupFree.keySet().forEach(id -> sizes.put(id, from.groupSizes().getOrDefault(id, 1)));
        return new AvailabilitySnapshot(from.campusZone(), days, from.sessionDuration(),
                from.distinctHeadcount(), from.requiredFeatures(), from.originalRoomId(),
                from.originalDate(), from.originalStartTime(), instructorFree, calendarOpen,
                periodStarts, groupFree, sizes, from.studentMemberships(), from.otherGroupBusy(),
                from.groupSessions(), from.travelTimes(), from.instructorPreferences(), rooms,
                load);
    }

    private static DailyLoad withoutDay(DailyLoad load, int dropped) {
        int[] taught = load.taughtSlots();
        if (dropped >= taught.length) {
            return load;
        }
        int[] kept = new int[taught.length - 1];
        for (int index = 0, to = 0; index < taught.length; index++) {
            if (index != dropped) {
                kept[to++] = taught[index];
            }
        }
        return new DailyLoad(kept, load.ceilingSlots());
    }

    private static long[] without(long[] masks, int dropped) {
        long[] kept = new long[masks.length - 1];
        for (int index = 0, to = 0; index < masks.length; index++) {
            if (index != dropped) {
                kept[to++] = masks[index];
            }
        }
        return kept;
    }

    private static String describe(AvailabilitySnapshot snapshot, Instant notBefore) {
        StringBuilder text = new StringBuilder();
        text.append("  legend: . free or open, # blocked; slot 0 is ")
                .append(SlotGrid.timeOf(0)).append(System.lineSeparator());
        text.append("  duration ").append(snapshot.sessionDuration())
                .append(" (").append(SlotGrid.slotsFor(snapshot.sessionDuration()))
                .append(" slots), zone ").append(snapshot.campusZone())
                .append(", notBefore ").append(notBefore).append(System.lineSeparator());
        for (int day = 0; day < snapshot.days().size(); day++) {
            text.append("  ").append(snapshot.days().get(day)).append(System.lineSeparator());
            text.append("    taught    ").append(taughtOn(snapshot, day)).append(" of ")
                    .append(snapshot.dailyLoad().ceilingSlots()).append(" slots")
                    .append(System.lineSeparator());
            text.append("    open      ").append(bits(snapshot.calendarOpen()[day]))
                    .append(System.lineSeparator());
            text.append("    boundary  ").append(bits(snapshot.periodStarts()[day]))
                    .append(System.lineSeparator());
            text.append("    teacher   ").append(bits(snapshot.instructorFree()[day]))
                    .append(System.lineSeparator());
            for (Map.Entry<UUID, long[]> group : snapshot.groupFree().entrySet()) {
                text.append("    group     ").append(bits(group.getValue()[day]))
                        .append(System.lineSeparator());
            }
            for (RoomSlots room : snapshot.eligibleRooms()) {
                text.append("    room ").append(String.format("%4d", room.capacity()))
                        .append(" ").append(bits(room.free()[day]))
                        .append(System.lineSeparator());
            }
        }
        return text.toString();
    }

    private static int taughtOn(AvailabilitySnapshot snapshot, int day) {
        int[] taught = snapshot.dailyLoad().taughtSlots();
        return day < taught.length ? taught[day] : 0;
    }

    private static String bits(long mask) {
        StringBuilder drawn = new StringBuilder();
        for (int slot = 0; slot < SlotGrid.SLOTS_PER_DAY; slot++) {
            drawn.append(isSet(mask, slot) ? '.' : '#');
        }
        return drawn.toString();
    }

    private static AvailabilitySnapshot generate(int seed) {
        Random dice = new Random(seed);
        int dayCount = 1 + dice.nextInt(3);
        int slots = 1 + dice.nextInt(8);
        List<LocalDate> days = new ArrayList<>();
        long[] open = new long[dayCount];
        long[] boundaries = new long[dayCount];
        long[] instructorFree = new long[dayCount];
        for (int day = 0; day < dayCount; day++) {
            days.add(MONDAY.plusDays(day));
            open[day] = openness(dice);
            boundaries[day] = dice.nextInt(4) == 0 ? SlotGrid.wholeDay()
                    : SlotGrid.everyHalfHour();
            instructorFree[day] = open[day] & ~busyness(dice);
        }

        Map<UUID, long[]> groupFree = new LinkedHashMap<>();
        Map<UUID, Integer> sizes = new LinkedHashMap<>();
        for (int group = 0; group < dice.nextInt(3); group++) {
            long[] free = new long[dayCount];
            for (int day = 0; day < dayCount; day++) {
                free[day] = open[day] & ~busyness(dice);
            }
            UUID id = new UUID(seed, group);
            groupFree.put(id, free);
            sizes.put(id, 1 + dice.nextInt(40));
        }

        List<RoomSlots> rooms = new ArrayList<>();
        for (int room = 0; room < dice.nextInt(4); room++) {
            long[] free = new long[dayCount];
            for (int day = 0; day < dayCount; day++) {
                free[day] = open[day] & ~busyness(dice);
            }
            rooms.add(new RoomSlots(new UUID(seed, 100L + room), new UUID(seed, 200L),
                    5 + dice.nextInt(200), Set.<Feature>of(), free));
        }

        int ceiling = dice.nextInt(3) == 0 ? 0 : slots + dice.nextInt(16);
        int[] taught = new int[dayCount];
        for (int day = 0; day < dayCount; day++) {
            taught[day] = ceiling == 0 ? 0 : dice.nextInt(ceiling + 1);
        }

        return new AvailabilitySnapshot(SOFIA, days, Duration.ofMinutes(15L * slots), 1, Set.of(),
                new UUID(seed, 300L), MONDAY.minusDays(7), SlotGrid.timeOf(0), instructorFree,
                open, boundaries, groupFree, sizes, Map.of(), Map.of(),
                Map.of(), TravelTimes.assuming(20), List.of(), rooms,
                new DailyLoad(taught, ceiling));
    }

    private static long openness(Random dice) {
        return switch (dice.nextInt(5)) {
            case 0 -> 0L;
            case 1 -> SlotGrid.wholeDay();
            case 2 -> SlotGrid.between(SlotGrid.timeOf(4), SlotGrid.timeOf(52));
            case 3 -> oneRun(dice);
            default -> SlotGrid.wholeDay() & ~busyness(dice);
        };
    }

    private static long oneRun(Random dice) {
        int start = dice.nextInt(SlotGrid.SLOTS_PER_DAY);
        int length = 1 + dice.nextInt(10);
        long mask = 0L;
        for (int slot = start; slot < Math.min(start + length, SlotGrid.SLOTS_PER_DAY); slot++) {
            mask |= 1L << slot;
        }
        return mask;
    }

    private static long busyness(Random dice) {
        return switch (dice.nextInt(4)) {
            case 0 -> 0L;
            case 1 -> SlotGrid.wholeDay();
            case 2 -> oneRun(dice);
            default -> dice.nextLong() & SlotGrid.wholeDay();
        };
    }
}
