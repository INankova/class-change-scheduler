package com.classchange.announcement.events;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ChangeAnnounced(UUID announcementId, UUID sessionId, String type, String reason,
                              String instructorMessage, UUID actorInstructorId,
                              UUID coverInstructorId, List<UUID> studentIds, ChangeFacts facts,
                              Instant undoDeadline, int revision, MovedTo movedTo,
                              boolean makeupToFollow, MovedTo madeUpAt) {

    public ChangeAnnounced {
        studentIds = List.copyOf(studentIds);
    }

    public ChangeAnnounced(UUID announcementId, UUID sessionId, String type, String reason,
                           String instructorMessage, UUID actorInstructorId,
                           UUID coverInstructorId, List<UUID> studentIds, ChangeFacts facts,
                           Instant undoDeadline, int revision, MovedTo movedTo,
                           boolean makeupToFollow) {
        this(announcementId, sessionId, type, reason, instructorMessage, actorInstructorId,
                coverInstructorId, studentIds, facts, undoDeadline, revision, movedTo,
                makeupToFollow, null);
    }
}
