package com.classchange.availability;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OpenDaysImmutabilityTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);

    @Test
    void theArraysHandedInCannotBeChangedBehindTheRecordsBack() {
        long[] open = { 0b1010L };
        long[] boundaries = { 0b0101L };

        OpenDays days = new OpenDays(new ArrayList<>(List.of(MONDAY)), open, boundaries);
        open[0] = 0L;
        boundaries[0] = 0L;

        assertThat(days.calendarOpen()[0]).isEqualTo(0b1010L);
        assertThat(days.periodStarts()[0]).isEqualTo(0b0101L);
    }

    @Test
    void theListOfDaysCannotBeAddedToAfterwards() {
        List<LocalDate> days = new ArrayList<>(List.of(MONDAY));

        OpenDays open = new OpenDays(days, new long[] { 1L }, new long[] { 1L });
        days.add(MONDAY.plusDays(1));

        assertThat(open.days()).containsExactly(MONDAY);
    }
}
