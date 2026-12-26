package com.classchange.notification;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

interface NotificationRepository extends JpaRepository<Notification, UUID> {

    List<Notification> findByAnnouncementIdOrderByCreatedAt(UUID announcementId);

    List<Notification> findByAnnouncementIdInOrderByCreatedAt(Collection<UUID> announcementIds);

    Page<Notification> findByRecipientStudentIdAndWithdrawnAtIsNullOrderByCreatedAtDesc(
            UUID studentId, Pageable page);

    Page<Notification> findByRecipientStudentIdAndReadAtIsNullAndWithdrawnAtIsNullOrderByCreatedAtDesc(
            UUID studentId, Pageable page);

    Optional<Notification> findByIdAndRecipientStudentIdAndWithdrawnAtIsNull(UUID notificationId,
                                                                             UUID studentId);

    List<Notification> findByRecipientStudentIdAndAnnouncementIdInAndWithdrawnAtIsNull(
            UUID studentId, Collection<UUID> announcementIds);

    long countByRecipientStudentIdAndReadAtIsNullAndWithdrawnAtIsNull(UUID studentId);
}
