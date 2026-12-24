package com.classchange.notification;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NoticeCalendarTest {

    private static final Instant STAMP = Instant.parse("2026-03-02T09:00:00Z");
    private static final String SESSION = "11111111-2222-3333-4444-555555555555";
    private static final String DOMAIN = "example.edu";

    private static NoticePayload facts(int revision, String zone) {
        return new NoticePayload(SESSION, revision, "DB101", "Databases", "2026-04-14", "10:00",
                "11:30", zone, "N-101", "Illness", "Sorry about this", null, false);
    }

    private static String icsFor(NotificationKind kind, int revision) {
        return NoticeCalendar.of(kind, facts(revision, "Europe/Sofia"), DOMAIN, STAMP)
                .orElseThrow();
    }

    @Test
    void theUidNamesTheSessionSoTheEntryIsUpdatedRatherThanDuplicated() {
        assertThat(icsFor(NotificationKind.CANCELLATION, 1))
                .contains("UID:" + SESSION + "@" + DOMAIN);
    }

    @Test
    void theSequenceGrowsWithEachChangeToTheSameSession() {
        assertThat(icsFor(NotificationKind.CANCELLATION, 1)).contains("SEQUENCE:0");
        assertThat(icsFor(NotificationKind.CANCELLATION, 2)).contains("SEQUENCE:1");
        assertThat(icsFor(NotificationKind.CANCELLATION, 5)).contains("SEQUENCE:4");
    }

    @Test
    void aCancellationAsksTheCalendarToRemoveTheClass() {
        assertThat(icsFor(NotificationKind.CANCELLATION, 1))
                .contains("METHOD:CANCEL")
                .contains("STATUS:CANCELLED");
    }

    @Test
    void aMakeUpAsksTheCalendarToAddTheClass() {
        assertThat(icsFor(NotificationKind.MAKEUP_SCHEDULED, 1))
                .contains("METHOD:REQUEST")
                .contains("STATUS:CONFIRMED");
    }

    @Test
    void theTimesAreLocalAndSayWhichZoneTheyBelongTo() {
        assertThat(icsFor(NotificationKind.CANCELLATION, 1))
                .contains("DTSTART;TZID=Europe/Sofia:20260414T100000")
                .contains("DTEND;TZID=Europe/Sofia:20260414T113000")
                .contains("DTSTAMP:20260302T090000Z");
    }

    @Test
    void theZoneBlockCarriesTheRealTransitionsAroundTheClass() {
        String ics = icsFor(NotificationKind.CANCELLATION, 1);

        assertThat(ics).contains("BEGIN:VTIMEZONE").contains("TZID:Europe/Sofia");
        assertThat(ics).contains("""
                BEGIN:DAYLIGHT\r
                DTSTART:20260329T030000\r
                TZOFFSETFROM:+0200\r
                TZOFFSETTO:+0300\r
                END:DAYLIGHT\r
                """);
        assertThat(ics).contains("""
                BEGIN:STANDARD\r
                DTSTART:20261025T040000\r
                TZOFFSETFROM:+0300\r
                TZOFFSETTO:+0200\r
                END:STANDARD\r
                """);
    }

    @Test
    void aZoneThatNeverChangesGetsASingleStandardObservance() {
        String ics = NoticeCalendar.of(NotificationKind.CANCELLATION, facts(1, "UTC"), DOMAIN,
                STAMP).orElseThrow();

        assertThat(ics).contains("TZID:UTC").contains("TZOFFSETFROM:+0000")
                .contains("TZOFFSETTO:+0000");
        assertThat(ics.split("BEGIN:STANDARD", -1)).hasSize(2);
        assertThat(ics).doesNotContain("BEGIN:DAYLIGHT");
    }

    @Test
    void aMoveCarriesTheNewTimeUnderTheSameUidSoTheEntryIsMovedNotDuplicated() {
        NoticePayload moved = new NoticePayload(SESSION, 2, "DB101", "Databases", "2026-04-14",
                "10:00", "11:30", "Europe/Sofia", "N-101", "Room flooded", null,
                new NewTime("2026-04-16", "14:00", "15:30", "A-110"), false);

        String ics = NoticeCalendar.of(NotificationKind.RESCHEDULE, moved, DOMAIN, STAMP)
                .orElseThrow();

        assertThat(ics)
                .contains("UID:" + SESSION + "@" + DOMAIN)
                .contains("SEQUENCE:1")
                .contains("METHOD:REQUEST")
                .contains("DTSTART;TZID=Europe/Sofia:20260416T140000")
                .contains("DTEND;TZID=Europe/Sofia:20260416T153000")
                .contains("LOCATION:A-110")
                .doesNotContain("20260414T100000");
    }

    @Test
    void aLineTooLongForTheFormatIsFoldedRatherThanTruncated() {
        NoticePayload wordy = new NoticePayload(SESSION, 1, "DB101",
                "Databases and the Theory of Relational Algebra for Second Year Students",
                "2026-04-14", "10:00", "11:30", "Europe/Sofia", "N-101", "Illness", null, null, false);

        Optional<String> ics = NoticeCalendar.of(NotificationKind.CANCELLATION, wordy, DOMAIN,
                STAMP);

        assertThat(ics).isPresent();
        assertThat(ics.orElseThrow()).contains("Relational Algebra");
        assertThat(ics.orElseThrow().lines())
                .allSatisfy(line -> assertThat(line.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        .hasSizeLessThanOrEqualTo(76));
    }
}
