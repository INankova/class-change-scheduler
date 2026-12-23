package com.classchange.announcement.events;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public record MovedTo(LocalDate localDate, LocalTime localStartTime, LocalTime localEndTime,
                      String roomCode, Instant startsAt) {
}
