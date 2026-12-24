package com.classchange.availability;

import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SlotGridTest {

    private static final int WHOLE_DAY = SlotGrid.SLOTS_PER_DAY;

    @Test
    void aSlotAndItsTimeAreTheSameThingReadFromEitherEnd() {
        assertThat(SlotGrid.slotOf(LocalTime.of(7, 0))).isZero();
        assertThat(SlotGrid.slotOf(LocalTime.of(10, 0))).isEqualTo(12);
        assertThat(SlotGrid.slotOf(LocalTime.of(21, 45))).isEqualTo(WHOLE_DAY - 1);

        for (int slot = 0; slot < WHOLE_DAY; slot++) {
            assertThat(SlotGrid.slotOf(SlotGrid.timeOf(slot))).isEqualTo(slot);
        }
    }

    @Test
    void aTimeOffTheGridIsRefusedBecauseItIsAMistakeNotData() {
        assertThat(SlotGrid.slotOf(LocalTime.of(10, 15))).isEqualTo(13);
        assertThatThrownBy(() -> SlotGrid.slotOf(LocalTime.of(10, 7)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aTimeOutsideTheGriddedDayIsRefused() {
        assertThat(SlotGrid.slotOf(LocalTime.of(7, 0))).isZero();
        assertThatThrownBy(() -> SlotGrid.slotOf(LocalTime.of(6, 45)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SlotGrid.slotOf(LocalTime.of(22, 0)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aDurationIsRoundedUpBecauseYouCannotHalfOccupyASlot() {
        assertThat(SlotGrid.slotsFor(Duration.ofMinutes(90))).isEqualTo(6);
        assertThat(SlotGrid.slotsFor(Duration.ofMinutes(15))).isOne();
        assertThat(SlotGrid.slotsFor(Duration.ofMinutes(50))).isEqualTo(4);
        assertThat(SlotGrid.slotsFor(Duration.ofMinutes(46))).isEqualTo(4);
    }

    @Test
    void aSessionOfNoLengthIsRefusedRatherThanFittingEverywhere() {
        assertThatThrownBy(() -> SlotGrid.slotsFor(Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SlotGrid.runsOfLength(allFree(), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aSlotOutsideTheDayHasNoTimeAndSaysSoRatherThanGuessing() {
        assertThat(SlotGrid.timeOf(0)).isEqualTo(LocalTime.of(7, 0));
        assertThatThrownBy(() -> SlotGrid.timeOf(-1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SlotGrid.timeOf(WHOLE_DAY))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aNegativeLengthIsRefusedLikeAZeroOne() {
        assertThatThrownBy(() -> SlotGrid.slotsFor(Duration.ofMinutes(-15)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SlotGrid.runsOfLength(allFree(), -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aRunOfOneSlotIsEveryFreeSlotThereIs() {
        long free = maskOf(0, 5, 6, 7, WHOLE_DAY - 1);

        assertThat(SlotGrid.runsOfLength(free, 1)).isEqualTo(free);
    }

    @Test
    void aRunNeedsEverySlotInItFreeNotJustItsEnds() {
        long withAHole = maskOf(10, 11, 13, 14, 15, 16);

        assertThat(startsIn(SlotGrid.runsOfLength(withAHole, 3))).containsExactly(13, 14);
    }

    @Test
    void aRunThatWouldOverrunTheTeachingDayIsNotAStart() {
        long theLastThree = maskOf(WHOLE_DAY - 3, WHOLE_DAY - 2, WHOLE_DAY - 1);

        assertThat(startsIn(SlotGrid.runsOfLength(theLastThree, 3)))
                .containsExactly(WHOLE_DAY - 3);
        assertThat(SlotGrid.runsOfLength(theLastThree, 4)).isZero();
    }

    @Test
    void aSessionExactlyAsLongAsTheDayStartsOnlyAtTheBeginning() {
        assertThat(startsIn(SlotGrid.runsOfLength(allFree(), WHOLE_DAY))).containsExactly(0);
        assertThat(SlotGrid.runsOfLength(allFree(), WHOLE_DAY + 1)).isZero();
    }

    @Test
    void bitsBeyondTheDayCannotInventAStart() {
        long rubbishAbove = allFree() | (0b1111L << WHOLE_DAY);

        assertThat(startsIn(SlotGrid.runsOfLength(rubbishAbove, 1)))
                .doesNotContain(WHOLE_DAY, WHOLE_DAY + 1, WHOLE_DAY + 2, WHOLE_DAY + 3)
                .hasSize(WHOLE_DAY);
    }

    @Test
    void theLastSlotsOfTheDayStillFormARunAndNothingAboveThemDoes() {
        long onlyTheTopOfTheDay = maskOf(WHOLE_DAY - 2, WHOLE_DAY - 1);

        assertThat(startsIn(SlotGrid.runsOfLength(onlyTheTopOfTheDay, 2)))
                .containsExactly(WHOLE_DAY - 2);
        assertThat(startsIn(SlotGrid.runsOfLength(1L << 63, 1))).isEmpty();
    }

    @Test
    void halfHourBoundariesAreEveryOtherSlotStartingAtTheTopOfTheDay() {
        assertThat(startsIn(SlotGrid.everyHalfHour()))
                .startsWith(0, 2, 4)
                .hasSize(WHOLE_DAY / 2);
        assertThat(SlotGrid.everyHalfHour() & maskOf(SlotGrid.slotOf(LocalTime.of(10, 15))))
                .isZero();
    }

    @Test
    void aBoundaryMaskRemovesStartsThatAreFreeButSociallyWrong() {
        long free = maskOf(12, 13, 14, 15, 16, 17);
        long runs = SlotGrid.runsOfLength(free, 2);

        assertThat(startsIn(runs)).containsExactly(12, 13, 14, 15, 16);
        assertThat(startsIn(runs & SlotGrid.everyHalfHour())).containsExactly(12, 14, 16);
    }

    @Test
    void aRangeCoversTheSlotsItStartsOnAndStopsBefore() {
        assertThat(startsIn(SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(9, 0))))
                .containsExactly(4, 5, 6, 7);
    }

    @Test
    void theEndOfARangeIsExclusiveSoTwoRangesThatMeetDoNotOverlap() {
        long morning = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(12, 0));
        long afternoon = SlotGrid.between(LocalTime.of(12, 0), LocalTime.of(16, 0));

        assertThat(morning & afternoon).isZero();
        assertThat(startsIn(morning | afternoon)).hasSize(32);
    }

    @Test
    void aRangeMayEndAtTheCloseOfTheDayEvenThoughThatIsNoStart() {
        assertThat(startsIn(SlotGrid.between(LocalTime.of(21, 0), LocalTime.of(22, 0))))
                .containsExactly(WHOLE_DAY - 4, WHOLE_DAY - 3, WHOLE_DAY - 2, WHOLE_DAY - 1);
    }

    @Test
    void aRangeThatEndsWhereItStartsOrEarlierCoversNothing() {
        assertThat(SlotGrid.between(LocalTime.of(10, 0), LocalTime.of(10, 15))).isNotZero();
        assertThat(SlotGrid.between(LocalTime.of(10, 0), LocalTime.of(10, 0))).isZero();
        assertThat(SlotGrid.between(LocalTime.of(12, 0), LocalTime.of(10, 0))).isZero();
    }

    @Test
    void aRangeIsClippedToTheGriddedDayRatherThanRefused() {
        assertThat(SlotGrid.between(LocalTime.of(6, 0), LocalTime.of(8, 0)))
                .isNotZero()
                .isEqualTo(SlotGrid.between(LocalTime.of(7, 0), LocalTime.of(8, 0)));
    }

    private static long allFree() {
        return (1L << WHOLE_DAY) - 1;
    }

    private static long maskOf(int... slots) {
        long mask = 0L;
        for (int slot : slots) {
            mask |= 1L << slot;
        }
        return mask;
    }

    private static List<Integer> startsIn(long mask) {
        List<Integer> starts = new ArrayList<>();
        for (long bits = mask; bits != 0; bits &= bits - 1) {
            starts.add(Long.numberOfTrailingZeros(bits));
        }
        return starts;
    }
}
