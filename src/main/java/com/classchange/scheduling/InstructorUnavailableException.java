package com.classchange.scheduling;

import java.time.Instant;
import java.util.UUID;

public class InstructorUnavailableException extends RuntimeException {

    private final UUID instructorId;
    private final transient Instant startsAt;
    private final transient Instant endsAt;

    InstructorUnavailableException(UUID instructorId, Instant startsAt, Instant endsAt, Throwable cause) {
        super("instructor " + instructorId + " already teaches during part of " + startsAt + " to " + endsAt, cause);
        this.instructorId = instructorId;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
    }

    public UUID getInstructorId() {
        return instructorId;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public Instant getEndsAt() {
        return endsAt;
    }
}
