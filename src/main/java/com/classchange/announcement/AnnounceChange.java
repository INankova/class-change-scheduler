package com.classchange.announcement;

import java.time.Instant;
import java.util.UUID;

public record AnnounceChange(ChangeType type, UUID sessionId, UUID actorInstructorId, String reason,
                             String instructorMessage, boolean requestMakeup,
                             boolean overrideShortNotice, UUID coverInstructorId,
                             Instant newStartsAt, UUID newRoomId, UUID originSessionId) {

    public static AnnounceChange of(ChangeType type, UUID sessionId, UUID actorInstructorId,
                                    String reason, String instructorMessage, boolean requestMakeup,
                                    boolean overrideShortNotice) {
        return new AnnounceChange(type, sessionId, actorInstructorId, reason, instructorMessage,
                requestMakeup, overrideShortNotice, null, null, null, null);
    }
}
