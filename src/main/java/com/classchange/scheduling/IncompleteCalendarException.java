package com.classchange.scheduling;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public class IncompleteCalendarException extends IllegalStateException {

    private final transient List<LocalDate> missingDates;

    IncompleteCalendarException(UUID termId, List<LocalDate> missingDates) {
        super("academic calendar for term " + termId + " has no row for "
                + missingDates.size() + " date(s), first missing: " + missingDates.getFirst());
        this.missingDates = List.copyOf(missingDates);
    }

    public List<LocalDate> getMissingDates() {
        return missingDates;
    }
}
