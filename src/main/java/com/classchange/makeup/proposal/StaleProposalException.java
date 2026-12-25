package com.classchange.makeup.proposal;

import java.util.List;
import java.util.UUID;

import com.classchange.makeup.Obstacle;

public class StaleProposalException extends IllegalStateException {

    private final UUID announcementId;
    private final UUID candidateId;
    private final List<Obstacle> inTheWay;

    public StaleProposalException(UUID announcementId, UUID candidateId, List<Obstacle> inTheWay) {
        super("candidate " + candidateId + " no longer stands: " + inTheWay);
        this.announcementId = announcementId;
        this.candidateId = candidateId;
        this.inTheWay = List.copyOf(inTheWay);
    }

    public UUID getAnnouncementId() {
        return announcementId;
    }

    public UUID getCandidateId() {
        return candidateId;
    }

    public List<Obstacle> getInTheWay() {
        return inTheWay;
    }
}
