package com.classchange.announcement;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ChangeAnnouncementRepository extends JpaRepository<ChangeAnnouncement, UUID> {

    List<ChangeAnnouncement> findBySessionIdOrderByCreatedAt(UUID sessionId);
}
