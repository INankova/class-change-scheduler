package com.classchange.web;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;

record MadeUpFor(UUID sessionId, String courseCode, LocalDate localDate,
                 @JsonFormat(pattern = "HH:mm") LocalTime localStartTime) {
}
