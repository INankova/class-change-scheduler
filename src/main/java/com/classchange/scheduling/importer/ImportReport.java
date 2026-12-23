package com.classchange.scheduling.importer;

import java.util.List;
import java.util.UUID;

import com.classchange.scheduling.MaterializationConflict;

public record ImportReport(UUID termId, int buildings, int rooms, int instructors, int groups,
                           int students, int courses, int series, int sessionsPublished,
                           List<MaterializationConflict> conflicts) {
}
