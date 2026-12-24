package com.classchange.makeup;

import java.util.Set;

public record Suggestion(Candidate candidate, ScoreBreakdown score, Tier tier,
                        Set<Relaxation> relaxations) {

    public Suggestion {
        relaxations = Set.copyOf(relaxations);
    }
}
