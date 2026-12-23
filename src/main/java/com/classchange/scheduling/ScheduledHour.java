package com.classchange.scheduling;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record ScheduledHour(UUID sessionId, String courseCode, String courseTitle,
                            Instant startsAt, Instant endsAt, LocalDate localDate,
                            LocalTime localStartTime, String zoneId, SessionStatus status,
                            String roomCode) {
}
