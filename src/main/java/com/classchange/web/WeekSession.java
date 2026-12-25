package com.classchange.web;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import com.classchange.scheduling.SessionStatus;
import com.fasterxml.jackson.annotation.JsonFormat;

public record WeekSession(UUID id,
                          String courseCode,
                          String courseTitle,
                          Instant startsAt,
                          Instant endsAt,
                          LocalDate localDate,
                          @JsonFormat(pattern = "HH:mm") LocalTime localStartTime,
                          @JsonFormat(pattern = "HH:mm") LocalTime localEndTime,
                          String zoneId,
                          SessionStatus status,
                          String roomCode,
                          Change change) {
}
