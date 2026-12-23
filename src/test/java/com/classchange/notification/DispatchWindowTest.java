package com.classchange.notification;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DispatchWindowTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final ZoneId AUCKLAND = ZoneId.of("Pacific/Auckland");
    private static final DispatchWindow WINDOW = new DispatchWindow(Duration.ofMinutes(5),
            Duration.ofHours(24), LocalTime.of(22, 0), LocalTime.of(7, 0));

    private static Instant sofia(int day, int hour, int minute) {
        return ZonedDateTime.of(LocalDate.of(2026, 4, day), LocalTime.of(hour, minute), SOFIA)
                .toInstant();
    }

    @Test
    void aClassStartingWithinADayWaitsOnlyForTheUndoToExpire() {
        Instant now = sofia(14, 15, 0);
        Instant undo = now.plusSeconds(10);

        assertThat(WINDOW.firstAttempt(now, undo, sofia(15, 10, 0), SOFIA)).isEqualTo(undo);
        assertThat(WINDOW.firstAttempt(now, undo, sofia(20, 10, 0), SOFIA)).isNotEqualTo(undo);
    }

    @Test
    void anOrdinaryChangeWaitsForTheCoalescingWindowAndNotJustTheGrace() {
        Instant now = sofia(14, 15, 0);
        Instant undo = now.plusSeconds(10);

        assertThat(WINDOW.firstAttempt(now, undo, sofia(20, 10, 0), SOFIA))
                .isEqualTo(now.plus(Duration.ofMinutes(5)))
                .isAfter(undo);
    }

    @Test
    void anEveningChangeIsHeldUntilSevenTheNextMorning() {
        Instant now = sofia(14, 23, 0);

        assertThat(WINDOW.firstAttempt(now, now.plusSeconds(10), sofia(20, 10, 0), SOFIA))
                .isEqualTo(sofia(15, 7, 0));
    }

    @Test
    void aChangeJustAfterMidnightIsHeldUntilSevenTheSameMorning() {
        Instant now = sofia(14, 2, 0);

        assertThat(WINDOW.firstAttempt(now, now.plusSeconds(10), sofia(20, 10, 0), SOFIA))
                .isEqualTo(sofia(14, 7, 0));
    }

    @Test
    void anUrgentChangeGoesOutInTheMiddleOfTheNight() {
        Instant now = sofia(14, 23, 0);
        Instant undo = now.plusSeconds(10);

        assertThat(WINDOW.firstAttempt(now, undo, sofia(15, 8, 0), SOFIA)).isEqualTo(undo);
        assertThat(WINDOW.firstAttempt(now, undo, sofia(20, 8, 0), SOFIA)).isNotEqualTo(undo);
    }

    @Test
    void theQuietHoursAreCampusTimeAndNotTheServersIdeaOfNight() {
        Instant now = sofia(14, 14, 0);

        assertThat(WINDOW.firstAttempt(now, now.plusSeconds(10), sofia(20, 10, 0), SOFIA))
                .isEqualTo(now.plus(Duration.ofMinutes(5)));
        assertThat(WINDOW.firstAttempt(now, now.plusSeconds(10), sofia(20, 10, 0), AUCKLAND))
                .isEqualTo(ZonedDateTime.of(LocalDate.of(2026, 4, 15), LocalTime.of(7, 0),
                        AUCKLAND).toInstant());
    }

    @Test
    void theQuietCheckLooksAtWhenTheEmailWouldLeaveNotWhenItWasAnnounced() {
        Instant now = sofia(14, 21, 58);

        assertThat(WINDOW.firstAttempt(now, now.plusSeconds(10), sofia(20, 10, 0), SOFIA))
                .isEqualTo(sofia(15, 7, 0));
    }

    @Test
    void exactlyADayAheadIsNotUrgentBecauseTheBoundaryHasToSitSomewhere() {
        Instant now = sofia(14, 15, 0);
        Instant undo = now.plusSeconds(10);

        assertThat(WINDOW.firstAttempt(now, undo, now.plus(Duration.ofHours(24)), SOFIA))
                .isEqualTo(now.plus(Duration.ofMinutes(5)));
        assertThat(WINDOW.firstAttempt(now, undo, now.plus(Duration.ofHours(23)), SOFIA))
                .isEqualTo(undo);
    }
}
