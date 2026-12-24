package com.classchange.notification;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

record Backoff(List<Duration> steps) {

    Optional<Instant> nextAttempt(int attemptsSoFar, Instant at) {
        if (attemptsSoFar < 1 || attemptsSoFar > steps.size()) {
            return Optional.empty();
        }
        return Optional.of(at.plus(steps.get(attemptsSoFar - 1)));
    }
}
