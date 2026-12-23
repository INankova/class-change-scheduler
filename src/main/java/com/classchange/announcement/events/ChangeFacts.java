package com.classchange.announcement.events;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public record ChangeFacts(String courseCode, String courseTitle, LocalDate localDate,
                          LocalTime localStartTime, LocalTime localEndTime, String zoneId,
                          String roomCode, Instant startsAt) {
}
