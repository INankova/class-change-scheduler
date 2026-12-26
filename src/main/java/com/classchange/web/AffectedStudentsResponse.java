package com.classchange.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.classchange.scheduling.AffectedGroup;

public record AffectedStudentsResponse(UUID sessionId, LocalDate on, List<AffectedGroup> groups,
                                       int distinctCount, int notifications) {
}
