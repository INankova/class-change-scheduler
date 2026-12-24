package com.classchange.announcement;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ChangeAnnouncementRepository extends JpaRepository<ChangeAnnouncement, UUID> {

    List<ChangeAnnouncement> findBySessionIdOrderByCreatedAt(UUID sessionId);

    Optional<ChangeAnnouncement> findByIdAndActorInstructorId(UUID announcementId,
                                                             UUID actorInstructorId);

    List<ChangeAnnouncement> findByStatusAndMakeupHoldUntilLessThanEqualOrderByCreatedAt(
            AnnouncementStatus status, Instant deadline);
}
