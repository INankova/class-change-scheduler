package com.classchange.notification;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NoticeMailTest {

    private static final String LINK = "http://localhost:8080/api/ack/dGVzdA.c2ln";

    private static final NoticePayload FACTS = new NoticePayload("s1", 1, "DB101", "Databases",
            "2026-01-13", "10:00", "11:30", "Europe/Sofia", "N-101", "Illness",
            "Sorry about this <script>alert(1)</script>", null, false);

    private static NoticePayload other() {
        return new NoticePayload("s2", 1, "ALG201", "Algorithms", "2026-01-15", "14:00", "15:30",
                "Europe/Sofia", "A-110", "Room flooded", null, null, false);
    }

    @Test
    void aReminderSaysSoBeforeAnythingElseInTheSubject() {
        NoticeMail reminder = NoticeMail.of(LINK,
                List.of(new Noticed(NotificationKind.CANCELLATION, FACTS)), true);

        assertThat(reminder.subject())
                .isEqualTo("Reminder: Cancelled: Databases — Tue 13 Jan, 10:00");
        assertThat(reminder.text())
                .isEqualTo(NoticeMail.of(LINK, NotificationKind.CANCELLATION, FACTS).text());
    }

    @Test
    void aReminderAboutSeveralChangesStillCountsThem() {
        NoticeMail reminder = NoticeMail.of(LINK,
                List.of(new Noticed(NotificationKind.CANCELLATION, FACTS),
                        new Noticed(NotificationKind.CANCELLATION, other())), true);

        assertThat(reminder.subject()).isEqualTo("Reminder: 2 changes to your classes");
    }

    @Test
    void aDigestCountsTheChangesBecauseNoSubjectHoldsFiveOfThem() {
        NoticeMail mail = NoticeMail.of(LINK, List.of(new Noticed(NotificationKind.CANCELLATION, FACTS),
                new Noticed(NotificationKind.CANCELLATION, other())));

        assertThat(mail.subject()).isEqualTo("2 changes to your classes");
    }

    @Test
    void aDigestListsEveryChangeWithItsOwnTimeAndReason() {
        NoticeMail mail = NoticeMail.of(LINK, List.of(new Noticed(NotificationKind.CANCELLATION, FACTS),
                new Noticed(NotificationKind.CANCELLATION, other())));

        assertThat(mail.text())
                .contains("Databases").contains("Tue 13 Jan").contains("Illness")
                .contains("Algorithms").contains("Thu 15 Jan").contains("Room flooded");
        assertThat(mail.html()).contains("Databases").contains("Algorithms");
    }

    @Test
    void theSoonestClassComesFirstWhicheverWasAnnouncedFirst() {
        NoticeMail mail = NoticeMail.of(LINK, List.of(new Noticed(NotificationKind.CANCELLATION, other()),
                new Noticed(NotificationKind.CANCELLATION, FACTS)));

        assertThat(mail.text().indexOf("Databases")).isLessThan(mail.text().indexOf("Algorithms"));
    }

    @Test
    void aDigestOfOneIsJustTheOrdinaryNotice() {
        NoticeMail alone = NoticeMail.of(LINK, List.of(new Noticed(NotificationKind.CANCELLATION, FACTS)));

        assertThat(alone).isEqualTo(NoticeMail.of(LINK, NotificationKind.CANCELLATION, FACTS));
        assertThat(alone.subject()).contains("Databases").contains("Tue 13 Jan");
    }

    @Test
    void aMoveSaysTheNewTimeInTheSubjectAndKeepsBothInTheBody() {
        NoticePayload moved = new NoticePayload("s1", 2, "DB101", "Databases", "2026-01-13",
                "09:00", "10:30", "Europe/Sofia", "N-101", "Room flooded", null,
                new NewTime("2026-01-14", "11:00", "12:30", "A-110"), false);

        NoticeMail mail = NoticeMail.of(LINK, NotificationKind.RESCHEDULE, moved);

        assertThat(mail.subject()).contains("Wed 14 Jan", "11:00").doesNotContain("09:00");
        assertThat(mail.text()).contains("09:00").contains("11:00").contains("A-110");
        assertThat(mail.html()).contains("11:00").contains("A-110");
    }

    @Test
    void theSubjectSaysWhatHappenedAndWhenWithoutNeedingTheBody() {
        assertThat(NoticeMail.of(LINK, NotificationKind.CANCELLATION, FACTS).subject())
                .isEqualTo("Cancelled: Databases — Tue 13 Jan, 10:00");
    }

    @Test
    void everyKindOfChangeIntroducesItselfDifferently() {
        assertThat(NoticeMail.of(LINK, NotificationKind.ABSENCE, FACTS).subject())
                .startsWith("Instructor away: Databases");
        assertThat(NoticeMail.of(LINK, NotificationKind.RESCHEDULE, FACTS).subject())
                .startsWith("Moved: Databases");
        assertThat(NoticeMail.of(LINK, NotificationKind.MAKEUP_SCHEDULED, FACTS).subject())
                .startsWith("Make-up: Databases");
    }

    @Test
    void theTextPartStandsOnItsOwn() {
        String text = NoticeMail.of(LINK, NotificationKind.CANCELLATION, FACTS).text();

        assertThat(text).contains("Databases", "Tue 13 Jan", "10:00", "Europe/Sofia", "N-101",
                "Illness");
        assertThat(text).doesNotContain("<p", "<br", "<html", "<a href");
    }

    @Test
    void theInstructorsWordsAreEscapedInHtmlAndLiteralInText() {
        NoticeMail mail = NoticeMail.of(LINK, NotificationKind.CANCELLATION, FACTS);

        assertThat(mail.text()).contains("Sorry about this <script>alert(1)</script>");
        assertThat(mail.html()).contains("&lt;script&gt;alert(1)&lt;/script&gt;")
                .doesNotContain("<script>");
    }

    @Test
    void theMailCarriesOneLinkToConfirmAndNoOtherCallToAction() {
        NoticeMail mail = NoticeMail.of(LINK, NotificationKind.CANCELLATION, FACTS);

        assertThat(mail.html()).containsOnlyOnce("<a href=\"" + LINK + "\"");
        assertThat(countOf(mail.html(), "<a href")).isOne();
        assertThat(countOf(mail.text(), LINK)).isOne();
    }

    @Test
    void theConfirmationLinkIsInBothPartsBecauseSomeClientsShowOnlyText() {
        NoticeMail mail = NoticeMail.of(LINK, NotificationKind.CANCELLATION, FACTS);

        assertThat(mail.text()).contains(LINK);
        assertThat(mail.html()).contains(LINK);
    }

    @Test
    void aDigestCarriesOneLinkForAllOfItRatherThanOnePerChange() {
        NoticeMail mail = NoticeMail.of(LINK, List.of(new Noticed(NotificationKind.CANCELLATION, FACTS),
                new Noticed(NotificationKind.RESCHEDULE, other())));

        assertThat(mail.text()).contains("Databases", "Algorithms");
        assertThat(countOf(mail.html(), "<a href")).isOne();
        assertThat(countOf(mail.text(), LINK)).isOne();
    }

    @Test
    void aNoticeWithNobodyToConfirmItSaysNothingAboutConfirming() {
        NoticeMail receipt = NoticeMail.of(null, NotificationKind.CANCELLATION, FACTS);

        assertThat(countOf(NoticeMail.of(LINK, NotificationKind.CANCELLATION, FACTS).html(),
                "<a href")).isOne();
        assertThat(receipt.html()).doesNotContain("<a href").doesNotContain("/api/ack/");
        assertThat(receipt.text()).doesNotContain("/api/ack/").doesNotContain("null");
    }

    @Test
    void aLinkIsEscapedInTheHrefBecauseItComesFromConfiguration() {
        NoticeMail mail = NoticeMail.of("http://h/api/ack/t?a=1&b=\"2\"",
                NotificationKind.CANCELLATION, FACTS);

        assertThat(mail.html()).contains("href=\"http://h/api/ack/t?a=1&amp;b=&quot;2&quot;\"");
        assertThat(mail.text()).contains("http://h/api/ack/t?a=1&b=\"2\"");
    }

    private static int countOf(String body, String needle) {
        return body.split(java.util.regex.Pattern.quote(needle), -1).length - 1;
    }

    @Test
    void aHeldNoticePromisesTheMakeupInBothPartsOrInNeither() {
        NoticePayload held = new NoticePayload("s1", 1, "DB101", "Databases", "2026-01-13",
                "10:00", "11:30", "Europe/Sofia", "N-101", "Illness", null, null, true);

        NoticeMail promised = NoticeMail.of(LINK, NotificationKind.CANCELLATION, held);
        NoticeMail plain = NoticeMail.of(LINK, NotificationKind.CANCELLATION, FACTS);

        assertThat(promised.text()).contains("A make-up class will be announced separately.");
        assertThat(promised.html()).contains("A make-up class will be announced separately.");
        assertThat(plain.text()).doesNotContain("make-up");
        assertThat(plain.html()).doesNotContain("make-up");
    }

    @Test
    void aNoticeThatAlreadyKnowsTheMakeupSaysWhenItIsRatherThanPromisingOne() {
        NoticePayload bothFacts = new NoticePayload("s1", 1, "DB101", "Databases", "2026-01-13",
                "10:00", "11:30", "Europe/Sofia", "N-101", "Illness", null, null, true,
                new NewTime("2026-01-20", "10:00", "11:30", "N-204"));

        NoticeMail mail = NoticeMail.of(LINK, NotificationKind.CANCELLATION, bothFacts);

        assertThat(mail.text()).contains("Tue 13 Jan")
                .contains("The make-up class is on 2026-01-20 from 10:00 to 11:30 in N-204.")
                .doesNotContain("announced separately");
        assertThat(mail.html()).contains("2026-01-20").contains("N-204")
                .doesNotContain("announced separately");
    }

    @Test
    void aNoticeWithoutARoomOrAMessageSaysNeitherRatherThanNull() {
        NoticePayload bare = new NoticePayload("s1", 1, "DB101", "Databases", "2026-01-13", "10:00",
                "11:30", "Europe/Sofia", null, "Illness", null, null, false);

        NoticeMail mail = NoticeMail.of(LINK, NotificationKind.CANCELLATION, bare);

        assertThat(mail.text()).contains("Databases", "Tue 13 Jan").doesNotContain("null");
        assertThat(mail.html()).contains("Databases").doesNotContain("null");
        assertThat(mail.subject()).contains("Databases").doesNotContain("null");
    }
}
