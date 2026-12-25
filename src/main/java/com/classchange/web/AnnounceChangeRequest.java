package com.classchange.web;

import java.time.Instant;
import java.util.UUID;

import com.classchange.announcement.ChangeType;

public record AnnounceChangeRequest(ChangeType type, UUID sessionId, String reason, String message,
                                    boolean requestMakeup, boolean overrideShortNotice,
                                    UUID coverInstructorId, Instant newStartsAt, UUID newRoomId,
                                    UUID originSessionId) {
}
