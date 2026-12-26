package com.classchange.notification;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.zone.ZoneOffsetTransition;
import java.time.zone.ZoneRules;
import java.util.Optional;

final class NoticeCalendar {

    private static final DateTimeFormatter LOCAL =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
    private static final DateTimeFormatter UTC =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");
    private static final int LINE_OCTETS = 75;

    private NoticeCalendar() {
    }

    static boolean isThereOneFor(NotificationKind kind, NoticePayload facts) {
        return facts.sessionId() != null
                && (kind != NotificationKind.RESCHEDULE || facts.movedTo() != null);
    }

    static String domainOf(String address) {
        return address.substring(address.indexOf('@') + 1);
    }

    static String nameFor(NoticePayload facts) {
        return facts.courseCode() + "-" + facts.localDate() + ".ics";
    }

    static Optional<String> of(NotificationKind kind, NoticePayload facts, String domain,
                               Instant stamp) {
        if (!isThereOneFor(kind, facts)) {
            return Optional.empty();
        }
        NewTime moved = kind == NotificationKind.RESCHEDULE ? facts.movedTo() : null;
        ZoneId zone = ZoneId.of(facts.zoneId());
        LocalDate date = LocalDate.parse(moved == null ? facts.localDate() : moved.localDate());
        LocalDateTime start = LocalDateTime.of(date, LocalTime.parse(
                moved == null ? facts.localStartTime() : moved.localStartTime()));
        LocalDateTime end = LocalDateTime.of(date, LocalTime.parse(
                moved == null ? facts.localEndTime() : moved.localEndTime()));
        boolean cancelling = kind == NotificationKind.CANCELLATION;

        StringBuilder ics = new StringBuilder();
        line(ics, "BEGIN:VCALENDAR");
        line(ics, "VERSION:2.0");
        line(ics, "PRODID:-//class-change-scheduler//notification//EN");
        line(ics, "METHOD:" + (cancelling ? "CANCEL" : "REQUEST"));
        timeZone(ics, zone, start.atZone(zone).toInstant());
        line(ics, "BEGIN:VEVENT");
        line(ics, "UID:" + facts.sessionId() + "@" + domain);
        line(ics, "SEQUENCE:" + Math.max(facts.revision() - 1, 0));
        line(ics, "DTSTAMP:" + UTC.format(stamp.atZone(ZoneOffset.UTC)));
        line(ics, "DTSTART;TZID=" + zone.getId() + ":" + LOCAL.format(start));
        line(ics, "DTEND;TZID=" + zone.getId() + ":" + LOCAL.format(end));
        line(ics, "SUMMARY:" + escape(facts.courseTitle() + " (" + facts.courseCode() + ")"));
        String where = moved == null ? facts.roomCode() : moved.roomCode();
        if (where != null) {
            line(ics, "LOCATION:" + escape(where));
        }
        line(ics, "DESCRIPTION:" + escape(headline(kind) + " — " + facts.reason()));
        line(ics, "STATUS:" + (cancelling ? "CANCELLED" : "CONFIRMED"));
        line(ics, "END:VEVENT");
        line(ics, "END:VCALENDAR");
        return Optional.of(ics.toString());
    }

    private static void timeZone(StringBuilder ics, ZoneId zone, Instant around) {
        ZoneRules rules = zone.getRules();
        line(ics, "BEGIN:VTIMEZONE");
        line(ics, "TZID:" + zone.getId());
        ZoneOffsetTransition previous = rules.previousTransition(around);
        ZoneOffsetTransition next = rules.nextTransition(around);
        if (previous == null && next == null) {
            observance(ics, "STANDARD", LocalDateTime.of(1970, 1, 1, 0, 0),
                    rules.getOffset(around), rules.getOffset(around));
        }
        if (previous != null) {
            observance(ics, rules.isDaylightSavings(previous.getInstant()) ? "DAYLIGHT" : "STANDARD",
                    previous.getDateTimeBefore(), previous.getOffsetBefore(),
                    previous.getOffsetAfter());
        }
        if (next != null) {
            observance(ics, rules.isDaylightSavings(next.getInstant()) ? "DAYLIGHT" : "STANDARD",
                    next.getDateTimeBefore(), next.getOffsetBefore(), next.getOffsetAfter());
        }
        line(ics, "END:VTIMEZONE");
    }

    private static void observance(StringBuilder ics, String kind, LocalDateTime at,
                                   ZoneOffset from, ZoneOffset to) {
        line(ics, "BEGIN:" + kind);
        line(ics, "DTSTART:" + LOCAL.format(at));
        line(ics, "TZOFFSETFROM:" + offset(from));
        line(ics, "TZOFFSETTO:" + offset(to));
        line(ics, "END:" + kind);
    }

    private static String offset(ZoneOffset offset) {
        int minutes = offset.getTotalSeconds() / 60;
        return "%s%02d%02d".formatted(minutes < 0 ? "-" : "+", Math.abs(minutes) / 60,
                Math.abs(minutes) % 60);
    }

    private static String headline(NotificationKind kind) {
        return switch (kind) {
            case ABSENCE -> "Instructor away";
            case CANCELLATION -> "Cancelled";
            case RESCHEDULE -> "Moved";
            case MAKEUP_SCHEDULED -> "Make-up";
        };
    }

    private static String escape(String raw) {
        return raw.replace("\\", "\\\\")
                .replace(";", "\\;")
                .replace(",", "\\,")
                .replace("\n", "\\n");
    }

    private static void line(StringBuilder ics, String content) {
        String rest = content;
        while (rest.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > LINE_OCTETS) {
            int cut = LINE_OCTETS;
            while (rest.substring(0, cut).getBytes(java.nio.charset.StandardCharsets.UTF_8)
                    .length > LINE_OCTETS) {
                cut--;
            }
            ics.append(rest, 0, cut).append("\r\n ");
            rest = rest.substring(cut);
        }
        ics.append(rest).append("\r\n");
    }
}
