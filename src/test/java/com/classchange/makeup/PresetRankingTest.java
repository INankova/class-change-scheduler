package com.classchange.makeup;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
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
import com.classchange.makeup.policy.Policies;
import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class PresetRankingTest extends AbstractIntegrationTest {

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
                "next-monday-11 0.8230", "thursday-week-two-10 0.7209",
                "tuesday-09 0.7104", "sunday-week-two-19 0.5757");
        assertThat(rankedUnder(Preset.SOONEST_POSSIBLE)).containsExactly(
                "tuesday-09 0.7627", "next-monday-11 0.7443",
                "thursday-week-two-10 0.6424", "sunday-week-two-19 0.5222");
        assertThat(rankedUnder(Preset.BEST_ATTENDANCE)).containsExactly(
                "next-monday-11 0.8826", "thursday-week-two-10 0.8150",
                "sunday-week-two-19 0.7191", "tuesday-09 0.6958");
        assertThat(rankedUnder(Preset.FEWEST_EXTRA_TRIPS)).containsExactly(
                "next-monday-11 0.8787", "thursday-week-two-10 0.5928",
                "tuesday-09 0.5653", "sunday-week-two-19 0.4933");
    }

    @Test
    void onlyTheSoonestPresetPutsTheEarliestSlotFirst() {
        assertThat(firstUnder(Preset.SOONEST_POSSIBLE)).isEqualTo("tuesday-09");
        assertThat(firstUnder(Preset.BALANCED)).isNotEqualTo("tuesday-09");
        assertThat(firstUnder(Preset.BEST_ATTENDANCE)).isNotEqualTo("tuesday-09");
        assertThat(firstUnder(Preset.FEWEST_EXTRA_TRIPS)).isNotEqualTo("tuesday-09");
    }

    @Test
    void theAttendancePresetDropsTheSlotThatKeepsAThirdOfThemAwayToTheBottom() {
        assertThat(rankedUnder(Preset.BEST_ATTENDANCE)).last()
                .asString().startsWith("tuesday-09");
        assertThat(rankedUnder(Preset.BALANCED)).last()
                .asString().startsWith("sunday-week-two-19");
    }

    @Test
    void theFewestTripsPresetOpensAWiderGapOnTheSlotBoltedOntoAnExistingDay() {
        assertThat(gapAtTheTop(Preset.FEWEST_EXTRA_TRIPS))
                .isGreaterThan(2 * gapAtTheTop(Preset.BALANCED));
    }

    @Test
    void thePresetsDoNotAllAgreeOnTheSameTimetable() {
        Set<List<String>> orders = new LinkedHashSet<>();
        for (Preset preset : Preset.values()) {
            orders.add(labelsUnder(preset));
        }

        assertThat(orders).hasSizeGreaterThan(2);
    }

    private String firstUnder(Preset preset) {
        return labelsUnder(preset).getFirst();
    }

    private List<String> labelsUnder(Preset preset) {
        List<String> labels = new ArrayList<>();
        rankedUnder(preset).forEach(row -> labels.add(row.substring(0, row.lastIndexOf(0x20))));
        return labels;
    }

    private double gapAtTheTop(Preset preset) {
        List<String> ranked = rankedUnder(preset);
        return scoreIn(ranked.getFirst()) - scoreIn(ranked.get(1));
    }

    private static double scoreIn(String row) {
        return Double.parseDouble(row.substring(row.lastIndexOf(0x20) + 1));
    }

    private List<String> rankedUnder(Preset preset) {
        SuggestionPolicy policy = policies.current(preset);
        AvailabilitySnapshot snapshot = theTimetable();
        List<Map.Entry<String, Double>> scored = new ArrayList<>();
        candidates().forEach((label, candidate) -> scored.add(Map.entry(label,
                ScoreBreakdown.of(snapshot, candidate, policy).total())));
        scored.sort(Comparator.comparingDouble(
                (Map.Entry<String, Double> entry) -> entry.getValue()).reversed());
        List<String> order = new ArrayList<>();
        scored.forEach(entry -> order.add(entry.getKey()
                + String.format(" %.4f", entry.getValue())));
        return order;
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
