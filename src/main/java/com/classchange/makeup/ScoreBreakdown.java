package com.classchange.makeup;

import java.util.EnumMap;
import java.util.Map;

import com.classchange.availability.AvailabilitySnapshot;

public record ScoreBreakdown(Map<Criterion, Double> raw, Map<Criterion, Double> weighted,
                             double total, int policyVersion, Preset preset) {

    public ScoreBreakdown {
        raw = Map.copyOf(raw);
        weighted = Map.copyOf(weighted);
    }

    public static ScoreBreakdown of(AvailabilitySnapshot snapshot, Sitting sitting,
                                    SuggestionPolicy policy) {
        return switch (sitting) {
            case Sitting.Once(Candidate only) -> of(snapshot, only, policy);
            case Sitting.Twice(Candidate first, Candidate second) ->
                    across(snapshot, first, second, policy);
        };
    }

    public static ScoreBreakdown of(AvailabilitySnapshot snapshot, Candidate candidate,
                                    SuggestionPolicy policy) {
        Map<Criterion, Double> raw = new EnumMap<>(Criterion.class);
        Map<Criterion, Double> weighted = new EnumMap<>(Criterion.class);
        double total = 0.0;
        for (Criterion criterion : Criterion.values()) {
            double score = SubScores.of(criterion, snapshot, candidate, policy);
            double weight = policy.weights().get(criterion);
            raw.put(criterion, score);
            weighted.put(criterion, score * weight);
            total += score * weight;
        }
        return new ScoreBreakdown(raw, weighted, total, policy.version(), policy.preset());
    }

    private static ScoreBreakdown across(AvailabilitySnapshot snapshot, Candidate first,
                                         Candidate second, SuggestionPolicy policy) {
        Map<Criterion, Double> raw = new EnumMap<>(Criterion.class);
        Map<Criterion, Double> weighted = new EnumMap<>(Criterion.class);
        double total = 0.0;
        for (Criterion criterion : Criterion.values()) {
            double score = criterion == Criterion.ATTENDANCE
                    ? SubScores.attendance(snapshot, first, second)
                    : Math.min(SubScores.of(criterion, snapshot, first, policy),
                            SubScores.of(criterion, snapshot, second, policy));
            double weight = policy.weights().get(criterion);
            raw.put(criterion, score);
            weighted.put(criterion, score * weight);
            total += score * weight;
        }
        return new ScoreBreakdown(raw, weighted, total, policy.version(), policy.preset());
    }
}
