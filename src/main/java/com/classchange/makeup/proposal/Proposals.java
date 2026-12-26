package com.classchange.makeup.proposal;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.classchange.makeup.Outcome;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Proposals {

    private final StoredProposalRepository stored;
    private final EntityManager entities;

    public Proposals(StoredProposalRepository stored, EntityManager entities) {
        this.stored = stored;
        this.entities = entities;
    }

    @Transactional
    public StoredProposal record(UUID announcementId, Outcome.Found found, Instant generatedAt) {
        return write(new StoredProposal(announcementId, found, generatedAt));
    }

    @Transactional
    public StoredProposal recordByHand(UUID announcementId, Outcome.Found found,
                                       Instant generatedAt) {
        return write(new StoredProposal(announcementId, found, generatedAt, true));
    }

    private StoredProposal write(StoredProposal fresh) {
        entities.persist(fresh);
        entities.flush();
        return fresh;
    }

    @Transactional
    public void confirm(UUID proposalId, UUID candidateId, UUID sessionId, Instant at) {
        StoredProposal proposal = stored.findById(proposalId)
                .orElseThrow(() -> new UnknownCandidateException(proposalId, candidateId));
        proposal.confirm(candidateId, sessionId, at);
        stored.saveAndFlush(proposal);
    }

    @Transactional(readOnly = true)
    public Optional<UUID> makeupSessionOf(UUID announcementId) {
        return stored.findByAnnouncementIdAndConfirmedCandidateIdIsNotNull(announcementId)
                .map(StoredProposal::getMakeupSessionId);
    }

    @Transactional(readOnly = true)
    public Optional<StoredProposal> mostRecentFor(UUID announcementId) {
        return stored.findFirstByAnnouncementIdOrderByGeneratedAtDesc(announcementId);
    }
}
