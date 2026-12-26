package com.classchange.makeup.proposal;

import java.util.UUID;

public class RoomNotFreeException extends IllegalStateException {

    private final transient UUID roomId;

    RoomNotFreeException(UUID roomId) {
        super("room " + roomId + " cannot be booked for that hour");
        this.roomId = roomId;
    }

    public UUID getRoomId() {
        return roomId;
    }
}
