package com.classchange.availability;

import java.util.Set;
import java.util.UUID;

public record RoomSlots(UUID roomId, UUID buildingId, int capacity, Set<Feature> features,
                        long[] free) {

    public RoomSlots {
        features = Set.copyOf(features);
        free = free.clone();
    }
}
