package com.classchange.availability;

import java.time.LocalDate;
import java.util.List;

public record OpenDays(List<LocalDate> days, long[] calendarOpen, long[] periodStarts) {

    public OpenDays {
        days = List.copyOf(days);
        calendarOpen = calendarOpen.clone();
        periodStarts = periodStarts.clone();
    }
}
