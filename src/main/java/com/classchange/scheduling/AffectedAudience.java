package com.classchange.scheduling;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record AffectedAudience(UUID sessionId, LocalDate on, List<AffectedGroup> groups,
                               List<AffectedStudent> students) {

    public AffectedAudience {
        groups = List.copyOf(groups);
        students = List.copyOf(students);
    }

    public int distinctCount() {
        return students.size();
    }
}
