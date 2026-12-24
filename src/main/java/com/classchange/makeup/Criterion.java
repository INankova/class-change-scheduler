package com.classchange.makeup;

import java.util.LinkedHashMap;
import java.util.Map;

public enum Criterion {

    ATTENDANCE(0.32),
    RECENCY(0.18),
    ADJACENCY(0.14),
    TIME_OF_DAY(0.10),
    ROOM_FIT(0.08),
    INSTRUCTOR_PREFERENCE(0.08),
    LOAD_BALANCE(0.06),
    TRAVEL(0.04);

    private final double defaultWeight;

    Criterion(double defaultWeight) {
        this.defaultWeight = defaultWeight;
    }

    public double defaultWeight() {
        return defaultWeight;
    }

    public static Map<Criterion, Double> defaultWeights() {
        Map<Criterion, Double> weights = new LinkedHashMap<>();
        for (Criterion criterion : values()) {
            weights.put(criterion, criterion.defaultWeight);
        }
        return Map.copyOf(weights);
    }
}
