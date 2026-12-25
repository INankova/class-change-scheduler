package com.classchange.makeup;

import java.time.Duration;
import java.util.Set;

public record Suggestion(Sitting sitting, ScoreBreakdown score, Tier tier,
                        Set<Relaxation> relaxations, Attendance attendance, Duration length) {

    public Suggestion {
        relaxations = Set.copyOf(relaxations);
    }
}
