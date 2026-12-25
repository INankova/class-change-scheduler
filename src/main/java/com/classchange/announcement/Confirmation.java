package com.classchange.announcement;

import java.util.List;
import java.util.UUID;

import com.classchange.makeup.Obstacle;
import com.classchange.makeup.proposal.Proposed;

public sealed interface Confirmation {

    record Confirmed(UUID makeupSessionId) implements Confirmation {
    }

    record Stale(List<Obstacle> inTheWay, Proposed refreshed) implements Confirmation {

        public Stale {
            if (inTheWay.isEmpty()) {
                throw new IllegalArgumentException(
                        "a proposal cannot be stale for no reason at all");
            }
            inTheWay = List.copyOf(inTheWay);
        }
    }
}
