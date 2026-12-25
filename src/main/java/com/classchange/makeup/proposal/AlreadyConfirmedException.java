package com.classchange.makeup.proposal;

import java.util.UUID;

public class AlreadyConfirmedException extends IllegalStateException {

    private final UUID proposalId;
    private final UUID candidateId;

    AlreadyConfirmedException(UUID proposalId, UUID candidateId) {
        super("proposal " + proposalId + " was already confirmed as candidate " + candidateId);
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
