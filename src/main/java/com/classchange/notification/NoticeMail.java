package com.classchange.notification;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

record NoticeMail(String subject, String text, String html) {

    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

    static NoticeMail of(NotificationKind kind, NoticePayload facts) {
        return of(List.of(new Noticed(kind, facts)));
    }

    static NoticeMail of(List<Noticed> items) {
        List<Noticed> inOrder = items.stream()
                .sorted(Comparator.comparing(Noticed::when))
                .toList();
        return inOrder.size() == 1
                ? single(inOrder.getFirst().kind(), inOrder.getFirst().facts())
                : digest(inOrder);
    }

    private static NoticeMail digest(List<Noticed> items) {
        String subject = items.size() + " changes to your classes";
        StringBuilder text = new StringBuilder(subject).append('\n').append('\n');
        StringBuilder html = new StringBuilder("<h2>").append(escape(subject)).append("</h2>\n");
        for (Noticed item : items) {
            NoticePayload facts = item.facts();
            NewTime moved = item.kind() == NotificationKind.RESCHEDULE ? facts.movedTo() : null;
            String when = moment(item.when());
            String where = moved == null ? facts.roomCode() : moved.roomCode();

            text.append(headline(item.kind())).append(": ").append(facts.courseTitle())
                    .append(" (").append(facts.courseCode()).append(")\n")
                    .append("    ").append(when)
                    .append(" (").append(facts.zoneId()).append(")");
            if (where != null) {
                text.append(", ").append(where);
            }
            text.append('\n');
            if (moved != null) {
                text.append("    Was: ")
                        .append(moment(facts.localDate(), facts.localStartTime())).append('\n');
            }
            text.append("    Reason: ").append(facts.reason()).append('\n').append('\n');

            html.append("<p><strong>").append(escape(headline(item.kind()))).append(": ")
                    .append(escape(facts.courseTitle())).append(" (")
                    .append(escape(facts.courseCode())).append(")</strong><br>\n")
                    .append(escape(when)).append(" (").append(escape(facts.zoneId())).append(")");
            if (where != null) {
                html.append(", ").append(escape(where));
            }
            html.append("<br>\n");
            if (moved != null) {
                html.append("Was: <s>")
                        .append(escape(moment(facts.localDate(), facts.localStartTime())))
                        .append("</s><br>\n");
            }
            html.append("Reason: ").append(escape(facts.reason())).append("</p>\n");
        }
        text.append("You are receiving this because you are enrolled in these classes.\n");
        html.append("<p>You are receiving this because you are enrolled in these classes.</p>\n");
        return new NoticeMail(subject, text.toString(), html.toString());
    }

    private static NoticeMail single(NotificationKind kind, NoticePayload facts) {
        NewTime moved = kind == NotificationKind.RESCHEDULE ? facts.movedTo() : null;
        String was = moment(facts.localDate(), facts.localStartTime());
        String when = moved == null ? was : moment(moved.localDate(), moved.localStartTime());
        String where = moved == null ? facts.roomCode() : moved.roomCode();
        String subject = headline(kind) + ": " + facts.courseTitle() + " — " + when;
        return new NoticeMail(subject, text(kind, facts, when, moved == null ? null : was, where),
                html(kind, facts, when, moved == null ? null : was, where));
    }

    private static String moment(LocalDateTime at) {
        return at.toLocalDate().format(DAY) + ", " + at.toLocalTime();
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
