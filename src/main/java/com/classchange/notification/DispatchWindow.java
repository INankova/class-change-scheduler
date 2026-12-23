package com.classchange.notification;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

record DispatchWindow(Duration coalesce, Duration urgency, LocalTime quietFrom, LocalTime quietTo) {

    Instant firstAttempt(Instant now, Instant undoDeadline, Instant startsAt, ZoneId zone) {
        if (Duration.between(now, startsAt).compareTo(urgency) < 0) {
            return undoDeadline;
        }
        return pastTheQuietHours(now.plus(coalesce), zone);
    }

    private Instant pastTheQuietHours(Instant at, ZoneId zone) {
        ZonedDateTime local = at.atZone(zone);
        LocalTime time = local.toLocalTime();
        if (!isQuiet(time)) {
            return at;
        }
        LocalDate morning = time.isBefore(quietTo)
                ? local.toLocalDate()
                : local.toLocalDate().plusDays(1);
        return ZonedDateTime.of(morning, quietTo, zone).toInstant();
    }

    private boolean isQuiet(LocalTime time) {
        return quietFrom.isAfter(quietTo)
                ? !time.isBefore(quietFrom) || time.isBefore(quietTo)
                : !time.isBefore(quietFrom) && time.isBefore(quietTo);
    }
}
