package com.classchange.announcement;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ChangeAnnouncementRepository extends JpaRepository<ChangeAnnouncement, UUID> {

    List<ChangeAnnouncement> findBySessionIdOrderByCreatedAt(UUID sessionId);

    List<ChangeAnnouncement> findBySessionIdInOrderByCreatedAt(Collection<UUID> sessionIds);

    List<ChangeAnnouncement> findByActorInstructorIdAndStatusOrderByCreatedAt(
            UUID actorInstructorId, AnnouncementStatus status);

    boolean existsBySessionIdAndCoverInstructorIdAndStatusNot(UUID sessionId,
            UUID coverInstructorId, AnnouncementStatus status);

    Optional<ChangeAnnouncement> findByIdAndActorInstructorId(UUID announcementId,
                                                             UUID actorInstructorId);

    List<ChangeAnnouncement> findByStatusAndMakeupHoldUntilLessThanEqualOrderByCreatedAt(
            AnnouncementStatus status, Instant deadline);

    List<ChangeAnnouncement> findByStatusAndAutoRemindedAtIsNullOrderByCreatedAt(
            AnnouncementStatus status);
}
