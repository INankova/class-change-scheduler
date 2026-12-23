package com.classchange.notification;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NoticeMailTest {

    private static final NoticePayload FACTS = new NoticePayload("s1", 1, "DB101", "Databases",
            "2026-01-13", "10:00", "11:30", "Europe/Sofia", "N-101", "Illness",
            "Sorry about this <script>alert(1)</script>");

    @Test
    void theSubjectSaysWhatHappenedAndWhenWithoutNeedingTheBody() {
        assertThat(NoticeMail.of(NotificationKind.CANCELLATION, FACTS).subject())
                .isEqualTo("Cancelled: Databases — Tue 13 Jan, 10:00");
    }

    @Test
    void everyKindOfChangeIntroducesItselfDifferently() {
        assertThat(NoticeMail.of(NotificationKind.ABSENCE, FACTS).subject())
                .startsWith("Instructor away: Databases");
        assertThat(NoticeMail.of(NotificationKind.RESCHEDULE, FACTS).subject())
                .startsWith("Moved: Databases");
        assertThat(NoticeMail.of(NotificationKind.MAKEUP_SCHEDULED, FACTS).subject())
                .startsWith("Make-up: Databases");
    }

    @Test
    void theTextPartStandsOnItsOwn() {
        String text = NoticeMail.of(NotificationKind.CANCELLATION, FACTS).text();

        assertThat(text).contains("Databases", "Tue 13 Jan", "10:00", "Europe/Sofia", "N-101",
                "Illness");
        assertThat(text).doesNotContain("<p", "<br", "<html", "<a href");
    }

    @Test
    void theInstructorsWordsAreEscapedInHtmlAndLiteralInText() {
        NoticeMail mail = NoticeMail.of(NotificationKind.CANCELLATION, FACTS);

        assertThat(mail.text()).contains("Sorry about this <script>alert(1)</script>");
        assertThat(mail.html()).contains("&lt;script&gt;alert(1)&lt;/script&gt;")
                .doesNotContain("<script>");
    }

    @Test
    void aNoticeWithoutARoomOrAMessageSaysNeitherRatherThanNull() {
        NoticePayload bare = new NoticePayload("s1", 1, "DB101", "Databases", "2026-01-13", "10:00",
                "11:30", "Europe/Sofia", null, "Illness", null);

        NoticeMail mail = NoticeMail.of(NotificationKind.CANCELLATION, bare);

        assertThat(mail.text()).contains("Databases", "Tue 13 Jan").doesNotContain("null");
        assertThat(mail.html()).contains("Databases").doesNotContain("null");
        assertThat(mail.subject()).contains("Databases").doesNotContain("null");
    }
}
