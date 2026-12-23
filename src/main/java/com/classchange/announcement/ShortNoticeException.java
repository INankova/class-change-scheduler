package com.classchange.announcement;

import java.time.Duration;
import java.util.UUID;

public class ShortNoticeException extends IllegalStateException {

    public ShortNoticeException(UUID sessionId, Duration until) {
        super("session " + sessionId + " " + describe(until)
                + ", which is short notice for students"
                + " - confirm explicitly to announce anyway");
    }

    private static String describe(Duration until) {
        if (until.isNegative() || until.isZero()) {
            return "has already started";
        }
        return "starts in " + until.toHours() + "h " + until.toMinutesPart() + "m";
    }
}
