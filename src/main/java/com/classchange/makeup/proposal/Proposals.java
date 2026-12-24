package com.classchange.makeup.proposal;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.classchange.makeup.Outcome;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Proposals {

    private final StoredProposalRepository stored;

    public Proposals(StoredProposalRepository stored) {
        this.stored = stored;
    }

    @Transactional
    public StoredProposal record(UUID announcementId, Outcome.Found found, Instant generatedAt) {
        return stored.saveAndFlush(new StoredProposal(announcementId, found, generatedAt));
    }

    @Transactional(readOnly = true)
    public Optional<StoredProposal> mostRecentFor(UUID announcementId) {
        return stored.findFirstByAnnouncementIdOrderByGeneratedAtDesc(announcementId);
    }
}
