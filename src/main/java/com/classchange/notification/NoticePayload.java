package com.classchange.notification;

record NoticePayload(String courseCode, String courseTitle, String localDate,
                     String localStartTime, String zoneId, String roomCode, String reason,
                     String instructorMessage) {
}
