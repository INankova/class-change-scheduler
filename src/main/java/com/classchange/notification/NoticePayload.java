package com.classchange.notification;

record NoticePayload(String sessionId, int revision, String courseCode, String courseTitle,
                     String localDate, String localStartTime, String localEndTime, String zoneId,
                     String roomCode, String reason, String instructorMessage, NewTime movedTo,
                     boolean makeupToFollow, NewTime madeUpAt) {

    NoticePayload(String sessionId, int revision, String courseCode, String courseTitle,
                  String localDate, String localStartTime, String localEndTime, String zoneId,
                  String roomCode, String reason, String instructorMessage, NewTime movedTo,
                  boolean makeupToFollow) {
        this(sessionId, revision, courseCode, courseTitle, localDate, localStartTime,
                localEndTime, zoneId, roomCode, reason, instructorMessage, movedTo,
                makeupToFollow, null);
    }
}
