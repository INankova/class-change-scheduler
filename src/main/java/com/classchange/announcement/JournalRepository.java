package com.classchange.announcement;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.repository.Repository;

interface JournalRepository extends Repository<JournalEntry, UUID> {

    JournalEntry save(JournalEntry entry);

    List<JournalEntry> findByActorInstructorIdAndRecordedAtAfterOrderByRecordedAt(
            UUID actorInstructorId, Instant since);

    List<JournalEntry> findByAnnouncementIdOrderByRecordedAt(UUID announcementId);
}
