package com.classchange.web;

import java.time.Instant;
import java.util.UUID;

import com.classchange.announcement.AnnouncementStatus;
import com.classchange.announcement.ChangeType;

public record AnnouncementResponse(UUID id, ChangeType type, UUID sessionId,
                                   AnnouncementStatus status, int affectedStudentCount,
                                   Instant createdAt, Instant notifiedAt, Instant undoDeadline) {
}
