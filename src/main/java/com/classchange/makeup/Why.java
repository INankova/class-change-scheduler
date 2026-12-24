package com.classchange.makeup;

import java.util.Set;

public sealed interface Why {

    record OneThing(Blocker blocker, int slotsItWouldFree) implements Why {

        public OneThing {
            if (slotsItWouldFree < 1) {
                throw new IllegalArgumentException("a blocker that frees nothing on its own is "
                        + "not the limiting factor: " + blocker);
            }
        }
    }

    record SeveralThings(Set<Blocker> eachBlockingEverything) implements Why {

        public SeveralThings {
            if (eachBlockingEverything.size() < 2) {
                throw new IllegalArgumentException("fewer than two things are not several: "
                        + eachBlockingEverything);
            }
            eachBlockingEverything = Set.copyOf(eachBlockingEverything);
        }
    }
}
