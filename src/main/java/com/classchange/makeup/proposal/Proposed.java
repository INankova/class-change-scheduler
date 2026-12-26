package com.classchange.makeup.proposal;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.classchange.makeup.Outcome;
import com.classchange.makeup.Sitting;

public record Proposed(Outcome outcome, Map<Sitting, UUID> candidateIds) {

    public Proposed {
        candidateIds = Map.copyOf(candidateIds);
    }

    static Proposed of(Outcome outcome, StoredProposal recorded) {
        Map<Sitting, UUID> ids = new LinkedHashMap<>();
        for (StoredCandidate candidate : recorded.candidates()) {
            ids.put(candidate.sitting(), candidate.getId());
        }
        return new Proposed(outcome, ids);
    }

    public UUID idOf(Sitting sitting) {
        UUID candidateId = candidateIds.get(sitting);
        if (candidateId == null) {
            throw new IllegalStateException(
                    "the ranking holds a slot the stored proposal does not: " + sitting);
        }
        return candidateId;
    }
}
