package com.classchange.scheduling;

import java.time.Instant;
import java.util.UUID;

public class RoomUnavailableException extends RuntimeException {

    private final UUID roomId;
    private final transient Instant startsAt;
    private final transient Instant endsAt;

    RoomUnavailableException(UUID roomId, Instant startsAt, Instant endsAt, Throwable cause) {
        super("room " + roomId + " is already booked for part of " + startsAt + " to " + endsAt, cause);
        this.roomId = roomId;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
    }

    public UUID getRoomId() {
        return roomId;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public Instant getEndsAt() {
        return endsAt;
    }
}
