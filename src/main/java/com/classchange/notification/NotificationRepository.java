package com.classchange.notification;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

interface NotificationRepository extends JpaRepository<Notification, UUID> {

    List<Notification> findByAnnouncementIdOrderByCreatedAt(UUID announcementId);

    Page<Notification> findByRecipientStudentIdOrderByCreatedAtDesc(UUID studentId, Pageable page);

    Page<Notification> findByRecipientStudentIdAndReadAtIsNullOrderByCreatedAtDesc(
            UUID studentId, Pageable page);

    Optional<Notification> findByIdAndRecipientStudentId(UUID notificationId, UUID studentId);

    long countByRecipientStudentIdAndReadAtIsNull(UUID studentId);
}
