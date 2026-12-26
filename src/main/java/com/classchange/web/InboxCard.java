package com.classchange.web;

import java.time.Instant;
import java.util.UUID;

import com.classchange.notification.NewTime;
import com.classchange.notification.NotificationKind;

record InboxCard(UUID id, NotificationKind kind, String said, String courseCode,
                 String courseTitle, String localDate, String localStartTime,
                 String localEndTime, String zoneId, String roomCode, String reason,
                 String instructorMessage, String arrivedOn, Instant createdAt, Instant readAt,
                 Instant acknowledgedAt, NewTime movedTo, boolean struckThrough, boolean calendar,
                 Clash clashesWith) {
}
