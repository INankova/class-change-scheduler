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
}
