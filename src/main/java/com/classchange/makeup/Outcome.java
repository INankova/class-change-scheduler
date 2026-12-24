package com.classchange.makeup;

import java.util.List;
import java.util.Set;

public sealed interface Outcome {

    record Found(Ranking ranking, Set<Relaxation> applied) implements Outcome {

        public Found {
            if (ranking.all().isEmpty()) {
                throw new IllegalArgumentException(
                        "an empty ranking is not a finding and must say why instead");
            }
            applied = Set.copyOf(applied);
        }
    }

    record NothingFound(Why why, List<NearMiss> nearMisses,
                        Set<Relaxation> everythingTried) implements Outcome {

        public NothingFound {
            nearMisses = List.copyOf(nearMisses);
            everythingTried = Set.copyOf(everythingTried);
        }
    }
}
