package com.classchange.web;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import com.classchange.notification.NewTime;
import com.fasterxml.jackson.annotation.JsonFormat;

record StudentHour(UUID sessionId, String courseCode, String courseTitle, LocalDate localDate,
                   @JsonFormat(pattern = "HH:mm") LocalTime localStartTime,
                   @JsonFormat(pattern = "HH:mm") LocalTime localEndTime, String zoneId,
                   String roomCode, String said, String reason, boolean struckThrough,
                   NewTime movedTo, MadeUpFor madeUpFor, UUID noticeId, Clash clashesWith) {
}
