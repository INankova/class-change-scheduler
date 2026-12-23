package com.classchange.notification;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

record NoticeMail(String subject, String text, String html) {

    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

    static NoticeMail of(NotificationKind kind, NoticePayload facts) {
        NewTime moved = kind == NotificationKind.RESCHEDULE ? facts.movedTo() : null;
        String was = moment(facts.localDate(), facts.localStartTime());
        String when = moved == null ? was : moment(moved.localDate(), moved.localStartTime());
        String where = moved == null ? facts.roomCode() : moved.roomCode();
        String subject = headline(kind) + ": " + facts.courseTitle() + " — " + when;
        return new NoticeMail(subject, text(kind, facts, when, moved == null ? null : was, where),
                html(kind, facts, when, moved == null ? null : was, where));
    }

    private static String moment(String date, String time) {
        return LocalDate.parse(date).format(DAY) + ", " + time;
    }

    private static String headline(NotificationKind kind) {
        return switch (kind) {
            case ABSENCE -> "Instructor away";
            case CANCELLATION -> "Cancelled";
            case RESCHEDULE -> "Moved";
            case MAKEUP_SCHEDULED -> "Make-up";
        };
    }

    private static String text(NotificationKind kind, NoticePayload facts, String when, String was,
                               String where) {
        StringBuilder body = new StringBuilder();
        body.append(headline(kind)).append(": ").append(facts.courseTitle()).append('\n')
                .append('\n')
                .append("Course:  ").append(facts.courseTitle())
                .append(" (").append(facts.courseCode()).append(")\n")
                .append("When:    ").append(when)
                .append(" (").append(facts.zoneId()).append(")\n");
        if (was != null) {
            body.append("Was:     ").append(was).append('\n');
        }
        if (where != null) {
            body.append("Room:    ").append(where).append('\n');
        }
        body.append("Reason:  ").append(facts.reason()).append('\n');
        if (hasSomethingToSay(facts.instructorMessage())) {
            body.append('\n').append("From your instructor:\n")
                    .append(facts.instructorMessage()).append('\n');
        }
        return body.append('\n')
                .append("You are receiving this because you are enrolled in this class.\n")
                .toString();
    }

    private static String html(NotificationKind kind, NoticePayload facts, String when, String was,
                               String where) {
        StringBuilder body = new StringBuilder();
        body.append("<h2>").append(escape(headline(kind))).append(": ")
                .append(escape(facts.courseTitle())).append("</h2>\n")
                .append("<p><strong>Course:</strong> ").append(escape(facts.courseTitle()))
                .append(" (").append(escape(facts.courseCode())).append(")<br>\n")
                .append("<strong>When:</strong> ").append(escape(when))
                .append(" (").append(escape(facts.zoneId())).append(")<br>\n");
        if (was != null) {
            body.append("<strong>Was:</strong> <s>").append(escape(was)).append("</s><br>\n");
        }
        if (where != null) {
            body.append("<strong>Room:</strong> ").append(escape(where)).append("<br>\n");
        }
        body.append("<strong>Reason:</strong> ").append(escape(facts.reason()))
                .append("</p>\n");
        if (hasSomethingToSay(facts.instructorMessage())) {
            body.append("<p><strong>From your instructor:</strong><br>\n")
                    .append(escape(facts.instructorMessage())).append("</p>\n");
        }
        return body.append("<p>You are receiving this because you are enrolled in this class.</p>\n")
                .toString();
    }

    private static boolean hasSomethingToSay(String message) {
        return message != null && !message.isBlank();
    }

    private static String escape(String raw) {
        return raw.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
