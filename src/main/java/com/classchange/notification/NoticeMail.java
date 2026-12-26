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

    static NoticeMail of(String ackLink, NotificationKind kind, NoticePayload facts) {
        return of(ackLink, List.of(new Noticed(kind, facts)));
    }

    static NoticeMail of(String ackLink, List<Noticed> items) {
        return of(ackLink, items, false);
    }

    static NoticeMail of(String ackLink, List<Noticed> items, boolean asReminder) {
        List<Noticed> inOrder = items.stream()
                .sorted(Comparator.comparing(Noticed::when))
                .toList();
        NoticeMail written = inOrder.size() == 1
                ? single(inOrder.getFirst().kind(), inOrder.getFirst().facts(), ackLink)
                : digest(inOrder, ackLink);
        return asReminder
                ? new NoticeMail("Reminder: " + written.subject(), written.text(), written.html())
                : written;
    }

    private static NoticeMail digest(List<Noticed> items, String ackLink) {
        String subject = items.size() + " changes to your classes";
        StringBuilder text = new StringBuilder(subject).append('\n').append('\n');
        StringBuilder html = new StringBuilder("<h2>").append(Html.escape(subject)).append("</h2>\n");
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

            html.append("<p><strong>").append(Html.escape(headline(item.kind()))).append(": ")
                    .append(Html.escape(facts.courseTitle())).append(" (")
                    .append(Html.escape(facts.courseCode())).append(")</strong><br>\n")
                    .append(Html.escape(when)).append(" (").append(Html.escape(facts.zoneId())).append(")");
            if (where != null) {
                html.append(", ").append(Html.escape(where));
            }
            html.append("<br>\n");
            if (moved != null) {
                html.append("Was: <s>")
                        .append(Html.escape(moment(facts.localDate(), facts.localStartTime())))
                        .append("</s><br>\n");
            }
            html.append("Reason: ").append(Html.escape(facts.reason())).append("</p>\n");
        }
        text.append(confirmText(ackLink))
                .append("You are receiving this because you are enrolled in these classes.\n");
        html.append(confirmHtml(ackLink))
                .append("<p>You are receiving this because you are enrolled in these classes.</p>\n");
        return new NoticeMail(subject, text.toString(), html.toString());
    }

    private static NoticeMail single(NotificationKind kind, NoticePayload facts, String ackLink) {
        NewTime moved = kind == NotificationKind.RESCHEDULE ? facts.movedTo() : null;
        String was = moment(facts.localDate(), facts.localStartTime());
        String when = moved == null ? was : moment(moved.localDate(), moved.localStartTime());
        String where = moved == null ? facts.roomCode() : moved.roomCode();
        String subject = headline(kind) + ": " + facts.courseTitle() + " — " + when;
        return new NoticeMail(subject,
                text(kind, facts, when, moved == null ? null : was, where, ackLink),
                html(kind, facts, when, moved == null ? null : was, where, ackLink));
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
                               String where, String ackLink) {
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
        body.append("Reason:  ").append(facts.reason()).append('\n').append(promise(facts));
        if (hasSomethingToSay(facts.instructorMessage())) {
            body.append('\n').append("From your instructor:\n")
                    .append(facts.instructorMessage()).append('\n');
        }
        return body.append(confirmText(ackLink))
                .append("You are receiving this because you are enrolled in this class.\n")
                .toString();
    }

    private static String html(NotificationKind kind, NoticePayload facts, String when, String was,
                               String where, String ackLink) {
        StringBuilder body = new StringBuilder();
        body.append("<h2>").append(Html.escape(headline(kind))).append(": ")
                .append(Html.escape(facts.courseTitle())).append("</h2>\n")
                .append("<p><strong>Course:</strong> ").append(Html.escape(facts.courseTitle()))
                .append(" (").append(Html.escape(facts.courseCode())).append(")<br>\n")
                .append("<strong>When:</strong> ").append(Html.escape(when))
                .append(" (").append(Html.escape(facts.zoneId())).append(")<br>\n");
        if (was != null) {
            body.append("<strong>Was:</strong> <s>").append(Html.escape(was)).append("</s><br>\n");
        }
        if (where != null) {
            body.append("<strong>Room:</strong> ").append(Html.escape(where)).append("<br>\n");
        }
        body.append("<strong>Reason:</strong> ").append(Html.escape(facts.reason()))
                .append("</p>\n").append(promiseHtml(facts));
        if (hasSomethingToSay(facts.instructorMessage())) {
            body.append("<p><strong>From your instructor:</strong><br>\n")
                    .append(Html.escape(facts.instructorMessage())).append("</p>\n");
        }
        return body.append(confirmHtml(ackLink))
                .append("<p>You are receiving this because you are enrolled in this class.</p>\n")
                .toString();
    }

    private static String promise(NoticePayload facts) {
        if (facts.madeUpAt() != null) {
            NewTime makeup = facts.madeUpAt();
            return "The make-up class is on " + makeup.localDate() + " from "
                    + makeup.localStartTime() + " to " + makeup.localEndTime()
                    + " in " + makeup.roomCode() + ".\n";
        }
        return facts.makeupToFollow()
                ? "A make-up class will be announced separately.\n"
                : "";
    }

    private static String promiseHtml(NoticePayload facts) {
        if (facts.madeUpAt() != null) {
            NewTime makeup = facts.madeUpAt();
            return "<p>The make-up class is on " + Html.escape(makeup.localDate())
                    + " from " + Html.escape(makeup.localStartTime()) + " to "
                    + Html.escape(makeup.localEndTime()) + " in "
                    + Html.escape(makeup.roomCode()) + ".</p>\n";
        }
        return facts.makeupToFollow()
                ? "<p>A make-up class will be announced separately.</p>\n"
                : "";
    }

    private static String confirmText(String ackLink) {
        return ackLink == null
                ? ""
                : "\nLet your instructor know you saw this:\n" + ackLink + "\n\n";
    }

    private static String confirmHtml(String ackLink) {
        return ackLink == null
                ? ""
                : "<p><a href=\"" + Html.escape(ackLink)
                        + "\">Let your instructor know you saw this</a></p>\n";
    }

    private static boolean hasSomethingToSay(String message) {
        return message != null && !message.isBlank();
    }
}
