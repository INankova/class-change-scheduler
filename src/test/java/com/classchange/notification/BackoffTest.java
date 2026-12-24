package com.classchange.notification;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BackoffTest {

    private static final Instant NOW = Instant.parse("2026-04-14T07:00:00Z");
    private static final Backoff SCHEDULE = new Backoff(List.of(Duration.ofMinutes(1),
            Duration.ofMinutes(5), Duration.ofMinutes(25), Duration.ofHours(2),
            Duration.ofHours(6)));

    @Test
    void theFirstRetryIsAMinuteAwayNotImmediate() {
        assertThat(SCHEDULE.nextAttempt(1, NOW)).contains(NOW.plus(Duration.ofMinutes(1)));
    }

    @Test
    void theScheduleIsTheOneTheDesignNames() {
        assertThat(List.of(1, 2, 3, 4, 5).stream()
                .map(attempts -> SCHEDULE.nextAttempt(attempts, NOW).orElseThrow())
                .map(next -> Duration.between(NOW, next))
                .toList())
                .containsExactly(Duration.ofMinutes(1), Duration.ofMinutes(5),
                        Duration.ofMinutes(25), Duration.ofHours(2), Duration.ofHours(6));
    }

    @Test
    void everyRetryWaitsLongerThanTheOneBefore() {
        Duration previous = Duration.ZERO;
        for (int attempts = 1; attempts <= 5; attempts++) {
            Duration wait = Duration.between(NOW, SCHEDULE.nextAttempt(attempts, NOW).orElseThrow());
            assertThat(wait).isGreaterThan(previous);
            previous = wait;
        }
    }

    @Test
    void theSixthFailureIsTheLastThereIsNoSeventhAttempt() {
        assertThat(SCHEDULE.nextAttempt(5, NOW)).isPresent();
        assertThat(SCHEDULE.nextAttempt(6, NOW)).isEmpty();
        assertThat(SCHEDULE.nextAttempt(60, NOW)).isEmpty();
    }

    @Test
    void nothingHasFailedYetSoThereIsNothingToSchedule() {
        assertThat(SCHEDULE.nextAttempt(1, NOW)).isPresent();
        assertThat(SCHEDULE.nextAttempt(0, NOW)).isEmpty();
    }

    @Test
    void aScheduleWithNoStepsGivesUpOnTheFirstFailure() {
        assertThat(new Backoff(List.of(Duration.ofMinutes(1))).nextAttempt(1, NOW)).isPresent();
        assertThat(new Backoff(List.of()).nextAttempt(1, NOW)).isEqualTo(Optional.empty());
    }
}
