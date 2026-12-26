package com.classchange.web;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.notification.DeliveryReport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class DeliveryView {

    private final Duration remindAgainAfter;
    private final Clock clock;

    DeliveryView(@Value("${classchange.notification.reminder-min-interval}") Duration remindAgainAfter,
                 Clock clock) {
        this.remindAgainAfter = remindAgainAfter;
        this.clock = clock;
    }

    DeliveryResponse of(ChangeAnnouncement announcement, DeliveryReport report) {
        Instant notifiedAt = announcement.getNotifiedAt();
        int told = report.notified();
        int waiting = report.unread().size();
        int unreachable = report.failed().size();
        Instant reminded = announcement.getLastRemindedAt();
        boolean canRemind = notifiedAt != null && waiting > 0 && !tooSoonAfter(reminded);

        return new DeliveryResponse(notifiedAt, heard(notifiedAt, told, waiting, unreachable),
                said(notifiedAt, told, waiting, unreachable), told, report.read(),
                report.acknowledged(), report.unread(), report.failed(), reminded, canRemind,
                reminders(reminded, waiting, canRemind));
    }

    String notAgainUntil(Instant from) {
        long minutes = Math.max(1, ChronoUnit.MINUTES.between(clock.instant(), from));
        return minutes < 60
                ? "That reminder went out just now. You can send another in " + minutes
                        + (minutes == 1 ? " minute" : " minutes") + "."
                : "That reminder went out recently. You can send another in "
                        + hours(minutes) + ".";
    }

    String roomAgainIn(String plainly, Instant roomAgainAt) {
        if (roomAgainAt == null) {
            return plainly;
        }
        long minutes = Math.max(1, ChronoUnit.MINUTES.between(clock.instant(), roomAgainAt));
        return plainly + " You can announce again in "
                + (minutes < 60 ? minutes + (minutes == 1 ? " minute" : " minutes")
                        : hours(minutes)) + ".";
    }

    private boolean tooSoonAfter(Instant reminded) {
        return reminded != null
                && Duration.between(reminded, clock.instant()).compareTo(remindAgainAfter) < 0;
    }

    private String reminders(Instant reminded, int waiting, boolean canRemind) {
        if (reminded == null) {
            return waiting == 0
                    ? "Everyone has opened it, so there is nobody to remind."
                    : "No reminder has gone out yet. The automatic one goes a day before the class.";
        }
        String last = "Last reminder " + howLongAgo(reminded) + ".";
        if (waiting == 0) {
            return last + " Everyone has opened it since.";
        }
        return canRemind ? last : last + " " + notAgainUntil(reminded.plus(remindAgainAfter));
    }

    private String howLongAgo(Instant at) {
        long minutes = ChronoUnit.MINUTES.between(at, clock.instant());
        if (minutes < 1) {
            return "just now";
        }
        if (minutes < 60) {
            return minutes + (minutes == 1 ? " minute ago" : " minutes ago");
        }
        return hours(minutes) + " ago";
    }

    private static String hours(long minutes) {
        long hours = minutes / 60;
        return hours + (hours == 1 ? " hour" : " hours");
    }

    private static Heard heard(Instant notifiedAt, int told, int waiting, int unreachable) {
        if (notifiedAt == null) {
            return Heard.NOT_SENT;
        }
        if (unreachable > 0) {
            return Heard.TROUBLE;
        }
        if (told == 0 || waiting == told) {
            return Heard.NOBODY_YET;
        }
        return waiting == 0 ? Heard.EVERYONE : Heard.SOME;
    }

    private static String said(Instant notifiedAt, int told, int waiting, int unreachable) {
        if (notifiedAt == null) {
            return "Not sent yet";
        }
        if (told == 0) {
            return "Nobody to tell";
        }
        if (unreachable > 0) {
            return unreachable == 1 ? "1 student could not be emailed"
                    : unreachable + " students could not be emailed";
        }
        if (waiting == told) {
            return told == 1 ? "The one student has not opened it yet"
                    : "None of the " + told + " have opened it yet";
        }
        if (waiting > 0) {
            return waiting + " of " + told + " have not opened it yet";
        }
        return told == 1 ? "The one student has opened it" : "All " + told + " have opened it";
    }
}
