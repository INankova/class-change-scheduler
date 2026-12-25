package com.classchange.makeup.proposal;

import java.util.UUID;

public class UnknownCandidateException extends IllegalArgumentException {

    private final UUID proposalId;
    private final UUID candidateId;

    UnknownCandidateException(UUID proposalId, UUID candidateId) {
        super("proposal " + proposalId + " has no candidate " + candidateId);
        this.proposalId = proposalId;
        this.candidateId = candidateId;
    }

    public UUID getProposalId() {
        return proposalId;
    }

    public UUID getCandidateId() {
        return candidateId;
    }
}
