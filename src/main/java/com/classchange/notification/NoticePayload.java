package com.classchange.notification;

record NoticePayload(String sessionId, int revision, String courseCode, String courseTitle,
                     String localDate, String localStartTime, String localEndTime, String zoneId,
                     String roomCode, String reason, String instructorMessage, NewTime movedTo,
                     boolean makeupToFollow) {
}
