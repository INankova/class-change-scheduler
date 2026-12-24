package com.classchange.notification;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

final class AckPage {

    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

    private AckPage() {
    }

    static String of(List<Noticed> items) {
        StringBuilder page = new StringBuilder("""
                <!DOCTYPE html>
                <html lang="en">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Thank you</title>
                </head>
                <body>
                <h1>Thank you</h1>
                """);
        page.append(items.size() == 1
                ? "<p>You have let your instructor know that you saw this change.</p>\n"
                : "<p>You have let your instructors know that you saw these changes.</p>\n");

        for (Noticed item : items) {
            NoticePayload facts = item.facts();
            NewTime moved = item.kind() == NotificationKind.RESCHEDULE ? facts.movedTo() : null;
            page.append("<section>\n<h2>")
                    .append(Html.escape(headline(item.kind()))).append(": ")
                    .append(Html.escape(facts.courseTitle())).append(" (")
                    .append(Html.escape(facts.courseCode())).append(")</h2>\n<p>")
                    .append(Html.escape(moment(moved == null ? facts.localDate() : moved.localDate(),
                            moved == null ? facts.localStartTime() : moved.localStartTime())))
                    .append(" (").append(Html.escape(facts.zoneId())).append(")");
            if (moved != null) {
                page.append("<br>\nWas: <s>")
                        .append(Html.escape(moment(facts.localDate(), facts.localStartTime())))
                        .append("</s>");
            }
            String where = moved == null || moved.roomCode() == null
                    ? facts.roomCode()
                    : moved.roomCode();
            if (where != null) {
                page.append("<br>\nRoom: ").append(Html.escape(where));
            }
            page.append("</p>\n</section>\n");
        }
        return page.append("<p>Nothing else is needed from you.</p>\n</body>\n</html>\n")
                .toString();
    }

    private static String headline(NotificationKind kind) {
        return switch (kind) {
            case ABSENCE -> "Instructor away";
            case CANCELLATION -> "Cancelled";
            case RESCHEDULE -> "Moved";
            case MAKEUP_SCHEDULED -> "Make-up class";
        };
    }

    private static String moment(String date, String time) {
        return LocalDate.parse(date).format(DAY) + ", " + LocalTime.parse(time);
    }
}
