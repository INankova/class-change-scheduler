package com.classchange.makeup;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.Feature;
import com.classchange.availability.GroupSession;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.TravelTimes;
import com.classchange.makeup.policy.Policies;
import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class PresetRankingTest extends AbstractIntegrationTest {

    private static Candidate leading(Suggestion offer) {
        return switch (offer.sitting()) {
            case Sitting.Once(Candidate only) -> only;
            case Sitting.Twice(Candidate first, _) -> first;
        };
    }

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);
    private static final UUID NORTH = UUID.randomUUID();
    private static final UUID SOUTH = UUID.randomUUID();
    private static final UUID SMALL_ROOM = UUID.randomUUID();
    private static final UUID BIG_ROOM = UUID.randomUUID();
    private static final int DAYS = 14;

    @Autowired
    private Policies policies;

    @Test
    void theExactOrderOnAFixedTimetableIsPinnedSoAWeightChangeCannotPassUnnoticed() {
        assertThat(rankedUnder(Preset.BALANCED)).containsExactly(
                "next-monday-11 RECOMMENDED 0.8230",
                "thursday-week-two-10 RECOMMENDED 0.7209",
                "sunday-week-two-19 RECOMMENDED 0.5757",
                "tuesday-09 COMPROMISE 0.7104");
        assertThat(rankedUnder(Preset.SOONEST_POSSIBLE)).containsExactly(
                "next-monday-11 RECOMMENDED 0.7443",
                "thursday-week-two-10 RECOMMENDED 0.6424",
                "sunday-week-two-19 RECOMMENDED 0.5222",
                "tuesday-09 COMPROMISE 0.7627");
        assertThat(rankedUnder(Preset.BEST_ATTENDANCE)).containsExactly(
                "next-monday-11 RECOMMENDED 0.8826",
                "thursday-week-two-10 RECOMMENDED 0.8150",
                "sunday-week-two-19 RECOMMENDED 0.7191",
                "tuesday-09 COMPROMISE 0.6958");
        assertThat(rankedUnder(Preset.FEWEST_EXTRA_TRIPS)).containsExactly(
                "next-monday-11 RECOMMENDED 0.8787",
                "thursday-week-two-10 RECOMMENDED 0.5928",
                "sunday-week-two-19 RECOMMENDED 0.4933",
                "tuesday-09 COMPROMISE 0.5653");
    }

    @Test
    void theAttendanceFloorOutranksEveryPresetIncludingTheOneInAHurry() {
        List<String> inAHurry = rankedUnder(Preset.SOONEST_POSSIBLE);

        assertThat(scoreIn(inAHurry.getLast()))
                .isGreaterThan(scoreIn(inAHurry.getFirst()));
        assertThat(inAHurry.getLast()).startsWith("tuesday-09 COMPROMISE");
        for (Preset preset : Preset.values()) {
            assertThat(rankedUnder(preset).getLast())
                    .as("%s", preset).startsWith("tuesday-09 COMPROMISE");
        }
    }

    @Test
    void onlyThePresetInAHurryPutsTheEarliestSlotFirstOnceEveryoneCanCome() {
        assertThat(rankedWhenEveryoneCanCome(Preset.SOONEST_POSSIBLE).getFirst())
                .startsWith("tuesday-09 RECOMMENDED");
        for (Preset preset : List.of(Preset.BALANCED, Preset.BEST_ATTENDANCE,
                Preset.FEWEST_EXTRA_TRIPS)) {
            assertThat(rankedWhenEveryoneCanCome(preset).getFirst())
                    .as("%s", preset).startsWith("next-monday-11 RECOMMENDED");
        }
    }

    @Test
    void theFewestTripsPresetOpensAWiderGapOnTheSlotBoltedOntoAnExistingDay() {
        assertThat(gapAtTheTop(Preset.FEWEST_EXTRA_TRIPS))
                .isGreaterThan(2 * gapAtTheTop(Preset.BALANCED));
    }

    @Test
    void thePresetsStopAgreeingOnceTheFloorIsOutOfTheWay() {
        Set<List<String>> withTheClash = new LinkedHashSet<>();
        Set<List<String>> withoutIt = new LinkedHashSet<>();
        for (Preset preset : Preset.values()) {
            withTheClash.add(labelsIn(rankedUnder(preset)));
            withoutIt.add(labelsIn(rankedWhenEveryoneCanCome(preset)));
        }

        assertThat(withTheClash).hasSize(1);
        assertThat(withoutIt).hasSizeGreaterThan(1);
    }

    private static List<String> labelsIn(List<String> ranked) {
        return ranked.stream().map(row -> row.substring(0, row.indexOf(0x20))).toList();
    }

    private double gapAtTheTop(Preset preset) {
        List<String> ranked = rankedUnder(preset);
        return scoreIn(ranked.getFirst()) - scoreIn(ranked.get(1));
    }

    private static double scoreIn(String row) {
        return Double.parseDouble(row.substring(row.lastIndexOf(0x20) + 1));
    }


    private List<String> rankedUnder(Preset preset) {
        return rankedOn(theTimetable(), preset);
    }

    private List<String> rankedWhenEveryoneCanCome(Preset preset) {
        return rankedOn(everyoneCanCome(), preset);
    }

    private List<String> rankedOn(AvailabilitySnapshot timetable, Preset preset) {
        Ranking ranking = Ranking.of(timetable, Sitting.each(List.copyOf(candidates().values())),
                policies.current(preset), Set.of());
        List<String> order = new ArrayList<>();
        ranking.all().forEach(offer -> order.add(labelOf(leading(offer))
                + " " + offer.tier() + String.format(" %.4f", offer.score().total())));
        return order;
    }

    private static String labelOf(Candidate candidate) {
        for (Map.Entry<String, Candidate> known : candidates().entrySet()) {
            if (known.getValue().equals(candidate)) {
                return known.getKey();
            }
        }
        throw new IllegalStateException("no label for " + candidate);
    }

    private static Map<String, Candidate> candidates() {
        Map<String, Candidate> slots = new LinkedHashMap<>();
        slots.put("tuesday-09", new Candidate(MONDAY.plusDays(1),
                SlotGrid.slotOf(LocalTime.of(9, 0)), SMALL_ROOM));
        slots.put("next-monday-11", new Candidate(MONDAY.plusDays(7),
                SlotGrid.slotOf(LocalTime.of(11, 0)), SMALL_ROOM));
        slots.put("thursday-week-two-10", new Candidate(MONDAY.plusDays(10),
                SlotGrid.slotOf(LocalTime.of(10, 0)), SMALL_ROOM));
        slots.put("sunday-week-two-19", new Candidate(MONDAY.plusDays(13),
                SlotGrid.slotOf(LocalTime.of(19, 0)), BIG_ROOM));
        return slots;
    }

    private static AvailabilitySnapshot theTimetable() {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        long[] everyDayOpen = new long[DAYS];
        long[] groupFree = new long[DAYS];
        long[] nowhereElse = new long[DAYS];
        for (int day = 0; day < DAYS; day++) {
            everyDayOpen[day] = open;
            groupFree[day] = open;
        }
        long nextMondayClass = SlotGrid.between(LocalTime.of(9, 0), LocalTime.of(11, 0));
        groupFree[7] = open & ~nextMondayClass;

        UUID theGroup = UUID.randomUUID();
        UUID elsewhere = UUID.randomUUID();
        long[] otherGroupBusy = nowhereElse.clone();
        otherGroupBusy[1] = SlotGrid.between(LocalTime.of(9, 0), LocalTime.of(10, 30));
        Map<UUID, Set<UUID>> who = new LinkedHashMap<>();
        for (int student = 0; student < 30; student++) {
            who.put(UUID.randomUUID(), student < 10 ? Set.of(elsewhere) : Set.<UUID>of());
        }

        return new AvailabilitySnapshot(SOFIA, theFortnight(), Duration.ofMinutes(90), 30,
                Set.of(), BIG_ROOM, MONDAY, LocalTime.of(10, 0), everyDayOpen, everyDayOpen,
                periodStarts(), Map.of(theGroup, groupFree), Map.of(theGroup, 30), who,
                Map.of(elsewhere, otherGroupBusy),
                Map.of(theGroup, List.of(new GroupSession(7,
                        SlotGrid.slotOf(LocalTime.of(9, 0)),
                        SlotGrid.slotOf(LocalTime.of(11, 0)), NORTH))),
                new TravelTimes(Map.of(NORTH, Map.of(SOUTH, 20, NORTH, 0),
                        SOUTH, Map.of(NORTH, 20, SOUTH, 0)), 20),
                List.of(),
                List.of(new RoomSlots(SMALL_ROOM, NORTH, 32, Set.<Feature>of(), everyDayOpen),
                        new RoomSlots(BIG_ROOM, SOUTH, 120, Set.<Feature>of(), everyDayOpen)));
    }

    private static AvailabilitySnapshot everyoneCanCome() {
        AvailabilitySnapshot clashing = theTimetable();
        return new AvailabilitySnapshot(clashing.campusZone(), clashing.days(),
                clashing.sessionDuration(), clashing.distinctHeadcount(),
                clashing.requiredFeatures(), clashing.originalRoomId(), clashing.originalDate(),
                clashing.originalStartTime(), clashing.instructorFree(),
                clashing.calendarOpen(), clashing.periodStarts(), clashing.groupFree(),
                clashing.groupSizes(), Map.of(), Map.of(), clashing.groupSessions(),
                clashing.travelTimes(), clashing.instructorPreferences(),
                clashing.eligibleRooms());
    }

    private static List<LocalDate> theFortnight() {
        List<LocalDate> days = new ArrayList<>();
        for (int day = 0; day < DAYS; day++) {
            days.add(MONDAY.plusDays(day));
        }
        return days;
    }

    private static long[] periodStarts() {
        long[] halfHourly = new long[DAYS];
        for (int day = 0; day < DAYS; day++) {
            halfHourly[day] = SlotGrid.everyHalfHour();
        }
        return halfHourly;
    }

}
