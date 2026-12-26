package com.classchange.makeup.proposal;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StoredProposalRepository extends JpaRepository<StoredProposal, UUID> {

    Optional<StoredProposal> findFirstByAnnouncementIdOrderByGeneratedAtDesc(UUID announcementId);

    Optional<StoredProposal> findByAnnouncementIdAndConfirmedCandidateIdIsNotNull(
            UUID announcementId);
}
