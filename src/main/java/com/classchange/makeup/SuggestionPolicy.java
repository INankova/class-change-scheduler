package com.classchange.makeup;

import java.util.Locale;
import java.util.Map;

public record SuggestionPolicy(int version, Preset preset, Map<Criterion, Double> weights,
                               double attendanceFloor, double comfortableHoursADay) {

    private static final double A_ROUNDING_ERROR = 1e-9;

    public SuggestionPolicy {
        if (version < 1) {
            throw new IllegalArgumentException(
                    "a policy without a version could never be explained later: " + version);
        }
        for (Criterion criterion : Criterion.values()) {
            Double weight = weights.get(criterion);
            if (weight == null) {
                throw new IllegalArgumentException("no weight was given for " + criterion);
            }
            if (weight < 0.0 || weight > 1.0) {
                throw new IllegalArgumentException("the weight for " + criterion
                        + " is outside the unit range: " + weight);
            }
        }
        double total = weights.values().stream().mapToDouble(Double::doubleValue).sum();
        if (Math.abs(total - 1.0) > A_ROUNDING_ERROR) {
            throw new IllegalArgumentException("the weights add up to "
                    + String.format(Locale.ROOT, "%.6f", total)
                    + " rather than 1.0, and are refused rather than normalised");
        }
        if (attendanceFloor < 0.0 || attendanceFloor > 1.0) {
            throw new IllegalArgumentException(
                    "the attendance floor is outside the unit range: " + attendanceFloor);
        }
        if (comfortableHoursADay <= 0.0) {
            throw new IllegalArgumentException(
                    "a day must have some comfortable hours in it: " + comfortableHoursADay);
        }
        weights = Map.copyOf(weights);
    }
}
