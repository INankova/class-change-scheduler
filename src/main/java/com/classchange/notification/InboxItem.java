package com.classchange.notification;

import java.time.Instant;
import java.util.UUID;

public record InboxItem(UUID id, NotificationKind kind, UUID sessionId, String courseCode,
                        String courseTitle, String localDate, String localStartTime,
                        String localEndTime, String zoneId, String roomCode, String reason,
                        String instructorMessage, Instant createdAt, Instant readAt,
                        Instant acknowledgedAt, NewTime movedTo, boolean calendar) {

    public boolean isUnread() {
        return readAt == null;
    }
}
