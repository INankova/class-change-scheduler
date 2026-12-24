package com.classchange.makeup;

import java.util.Set;

public record Suggestion(Sitting sitting, ScoreBreakdown score, Tier tier,
                        Set<Relaxation> relaxations) {

    public Suggestion {
        relaxations = Set.copyOf(relaxations);
    }
}
