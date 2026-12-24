package com.classchange.makeup;

import java.util.Set;
import java.util.UUID;

public record Obstacle(Blocker kind, Set<UUID> what) {

    public Obstacle {
        what = Set.copyOf(what);
    }
}
