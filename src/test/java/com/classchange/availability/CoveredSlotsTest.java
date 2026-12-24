package com.classchange.availability;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CoveredSlotsTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final ZoneId LINE_ISLANDS = ZoneId.of("Pacific/Kiritimati");
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);
    private static final LocalDate SPRINGS_FORWARD = LocalDate.of(2026, 3, 29);
    private static final LocalDate FALLS_BACK = LocalDate.of(2026, 10, 25);

    @Test
    void anIntervalCoversTheSlotsItRunsThrough() {
        long covered = SlotGrid.coveredOn(MONDAY, SOFIA,
                at(MONDAY, LocalTime.of(10, 0), SOFIA), at(MONDAY, LocalTime.of(11, 30), SOFIA));

        assertThat(slotsIn(covered)).containsExactly(12, 13, 14, 15, 16, 17);
    }

    @Test
    void anIntervalThatStopsOnASlotBoundaryLeavesThatSlotFree() {
        long until1130 = SlotGrid.coveredOn(MONDAY, SOFIA,
                at(MONDAY, LocalTime.of(10, 0), SOFIA), at(MONDAY, LocalTime.of(11, 30), SOFIA));
        long from1130 = SlotGrid.coveredOn(MONDAY, SOFIA,
                at(MONDAY, LocalTime.of(11, 30), SOFIA), at(MONDAY, LocalTime.of(13, 0), SOFIA));

        assertThat(until1130 & from1130).isZero();
        assertThat(slotsIn(until1130)).doesNotContain(SlotGrid.slotOf(LocalTime.of(11, 30)));
        assertThat(slotsIn(from1130)).startsWith(SlotGrid.slotOf(LocalTime.of(11, 30)));
    }

    @Test
    void anIntervalOffTheGridTakesEverySlotItPartlyFills() {
        long covered = SlotGrid.coveredOn(MONDAY, SOFIA,
                at(MONDAY, LocalTime.of(10, 7), SOFIA), at(MONDAY, LocalTime.of(11, 37), SOFIA));

        assertThat(slotsIn(covered)).containsExactly(12, 13, 14, 15, 16, 17, 18);
    }

    @Test
    void anIntervalOnAnotherDayCoversNothingHere() {
        Instant from = at(MONDAY.plusDays(1), LocalTime.of(10, 0), SOFIA);
        Instant to = at(MONDAY.plusDays(1), LocalTime.of(11, 30), SOFIA);

        assertThat(SlotGrid.coveredOn(MONDAY.plusDays(1), SOFIA, from, to)).isNotZero();
        assertThat(SlotGrid.coveredOn(MONDAY, SOFIA, from, to)).isZero();
        assertThat(SlotGrid.coveredOn(MONDAY.plusDays(2), SOFIA, from, to)).isZero();
    }

    @Test
    void anIntervalOutsideTheGriddedHoursCoversNothingEvenOnTheRightDay() {
        assertThat(SlotGrid.coveredOn(MONDAY, SOFIA,
                at(MONDAY, LocalTime.of(7, 0), SOFIA), at(MONDAY, LocalTime.of(7, 15), SOFIA)))
                .isNotZero();
        assertThat(SlotGrid.coveredOn(MONDAY, SOFIA,
                at(MONDAY, LocalTime.of(5, 0), SOFIA), at(MONDAY, LocalTime.of(6, 30), SOFIA)))
                .isZero();
        assertThat(SlotGrid.coveredOn(MONDAY, SOFIA,
                at(MONDAY, LocalTime.of(22, 0), SOFIA), at(MONDAY, LocalTime.of(23, 30), SOFIA)))
                .isZero();
    }

    @Test
    void anIntervalWiderThanTheDayCoversAllOfIt() {
        long covered = SlotGrid.coveredOn(MONDAY, SOFIA,
                at(MONDAY.minusDays(1), LocalTime.of(12, 0), SOFIA),
                at(MONDAY.plusDays(1), LocalTime.of(12, 0), SOFIA));

        assertThat(slotsIn(covered)).hasSize(SlotGrid.SLOTS_PER_DAY);
    }

    @Test
    void anIntervalRunningIntoTheDayIsClippedToItsOpening() {
        long covered = SlotGrid.coveredOn(MONDAY, SOFIA,
                at(MONDAY.minusDays(1), LocalTime.of(20, 0), SOFIA),
                at(MONDAY, LocalTime.of(9, 0), SOFIA));

        assertThat(slotsIn(covered)).containsExactly(0, 1, 2, 3, 4, 5, 6, 7);
    }

    @Test
    void theMaskFollowsTheGivenZoneAndNotTheMachines() {
        Instant from = at(MONDAY, LocalTime.of(10, 0), SOFIA);
        Instant to = at(MONDAY, LocalTime.of(11, 30), SOFIA);

        assertThat(slotsIn(SlotGrid.coveredOn(MONDAY, SOFIA, from, to)))
                .containsExactly(12, 13, 14, 15, 16, 17);
        assertThat(SlotGrid.coveredOn(MONDAY, LINE_ISLANDS, from, to))
                .isNotEqualTo(SlotGrid.coveredOn(MONDAY, SOFIA, from, to));
    }

    @Test
    void aSessionKeepsItsSlotsOnTheDayTheClocksGoForward() {
        long covered = SlotGrid.coveredOn(SPRINGS_FORWARD, SOFIA,
                at(SPRINGS_FORWARD, LocalTime.of(10, 0), SOFIA),
                at(SPRINGS_FORWARD, LocalTime.of(11, 30), SOFIA));

        assertThat(slotsIn(covered)).containsExactly(12, 13, 14, 15, 16, 17);
    }

    @Test
    void aSessionKeepsItsSlotsOnTheDayTheClocksGoBack() {
        long covered = SlotGrid.coveredOn(FALLS_BACK, SOFIA,
                at(FALLS_BACK, LocalTime.of(10, 0), SOFIA),
                at(FALLS_BACK, LocalTime.of(11, 30), SOFIA));

        assertThat(slotsIn(covered)).containsExactly(12, 13, 14, 15, 16, 17);
    }

    @Test
    void theDayTheClocksChangeIsStillMeasuredFromItsOwnMidnight() {
        Instant from = at(SPRINGS_FORWARD, LocalTime.of(10, 0), SOFIA);
        Instant to = at(SPRINGS_FORWARD, LocalTime.of(11, 30), SOFIA);

        assertThat(SlotGrid.coveredOn(SPRINGS_FORWARD, SOFIA, from, to)).isNotZero();
        assertThat(SlotGrid.coveredOn(SPRINGS_FORWARD.minusDays(1), SOFIA, from, to)).isZero();
        assertThat(SlotGrid.coveredOn(SPRINGS_FORWARD.plusDays(1), SOFIA, from, to)).isZero();
    }

    @Test
    void anIntervalThatEndsWhereItStartsCoversNothing() {
        Instant moment = at(MONDAY, LocalTime.of(10, 0), SOFIA);

        assertThat(SlotGrid.coveredOn(MONDAY, SOFIA, moment, moment.plusSeconds(1))).isNotZero();
        assertThat(SlotGrid.coveredOn(MONDAY, SOFIA, moment, moment)).isZero();
    }

    @Test
    void aMomentInsideASlotTakesTheWholeSlotBecauseHalfASlotIsNotBookable() {
        Instant moment = at(MONDAY, LocalTime.of(10, 7), SOFIA);

        assertThat(slotsIn(SlotGrid.coveredOn(MONDAY, SOFIA, moment, moment.plusSeconds(60))))
                .containsExactly(12);
    }

    @Test
    void anEmptyIntervalCoversNothingEvenWhenItSitsInsideASlot() {
        Instant offTheGrid = at(MONDAY, LocalTime.of(10, 7), SOFIA);

        assertThat(SlotGrid.coveredOn(MONDAY, SOFIA, offTheGrid, offTheGrid.plusSeconds(1)))
                .isNotZero();
        assertThat(SlotGrid.coveredOn(MONDAY, SOFIA, offTheGrid, offTheGrid)).isZero();
    }

    @Test
    void secondsPastASlotBoundaryStillTakeThatSlot() {
        long covered = SlotGrid.coveredOn(MONDAY, SOFIA,
                at(MONDAY, LocalTime.of(10, 0), SOFIA),
                at(MONDAY, LocalTime.of(11, 30), SOFIA).plusSeconds(30));

        assertThat(slotsIn(covered)).containsExactly(12, 13, 14, 15, 16, 17, 18);
    }

    private static Instant at(LocalDate day, LocalTime time, ZoneId zone) {
        return ZonedDateTime.of(day, time, zone).toInstant();
    }

    private static List<Integer> slotsIn(long mask) {
        List<Integer> slots = new ArrayList<>();
        for (long bits = mask; bits != 0; bits &= bits - 1) {
            slots.add(Long.numberOfTrailingZeros(bits));
        }
        return slots;
    }
}
