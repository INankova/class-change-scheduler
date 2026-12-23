package com.classchange.scheduling;

import java.util.List;

public record MaterializationResult(List<ClassSession> published, List<MaterializationConflict> conflicts) {

    public boolean isComplete() {
        return conflicts.isEmpty();
    }
}
