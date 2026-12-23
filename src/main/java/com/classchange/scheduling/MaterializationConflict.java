package com.classchange.scheduling;

import java.time.LocalDate;

public record MaterializationConflict(LocalDate date, Reason reason, String detail) {

    public enum Reason {
        ROOM_TAKEN,
        INSTRUCTOR_BUSY,
        CLOCK_HAS_NO_SUCH_TIME
    }
}
