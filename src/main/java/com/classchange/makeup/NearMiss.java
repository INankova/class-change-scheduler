package com.classchange.makeup;

import java.time.LocalDate;
import java.util.List;

public record NearMiss(LocalDate date, int startSlot, List<Obstacle> blockedBy) {

    public NearMiss {
        if (blockedBy.isEmpty()) {
            throw new IllegalArgumentException("a time that nothing blocks is not a near miss "
                    + "but a candidate: " + date + " slot " + startSlot);
        }
        blockedBy = List.copyOf(blockedBy);
    }
}
