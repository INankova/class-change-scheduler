package com.classchange.availability;

import java.time.LocalDate;

public record SearchTerms(LocalDate from, LocalDate to, int atMostTeachingDays,
                          boolean intoTheEvening, boolean halfLength,
                          boolean onlyThoseWhoCanCome, boolean onlyRequiredFeatures) {

    public SearchTerms {
        if (atMostTeachingDays < 1) {
            throw new IllegalArgumentException(
                    "a window without a single teaching day in it cannot be searched: "
                            + atMostTeachingDays);
        }
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("the window ends before it starts: "
                    + from + " to " + to);
        }
    }

    public static SearchTerms asTimetabled(LocalDate from, LocalDate to, int atMostTeachingDays) {
        return new SearchTerms(from, to, atMostTeachingDays, false, false, false, false);
    }
}
