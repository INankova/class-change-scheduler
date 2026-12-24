package com.classchange.makeup;

import java.util.Set;

public record Climb(Ranking ranking, Set<Relaxation> applied) {

    public Climb {
        applied = Set.copyOf(applied);
    }
}
