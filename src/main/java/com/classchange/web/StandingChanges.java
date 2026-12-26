package com.classchange.web;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.classchange.announcement.AnnouncementStatus;
import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.announcement.ChangeAnnouncementRepository;
import org.springframework.stereotype.Component;

@Component
class StandingChanges {

    private final ChangeAnnouncementRepository announcements;

    StandingChanges(ChangeAnnouncementRepository announcements) {
        this.announcements = announcements;
    }

    Map<UUID, ChangeAnnouncement> onSessions(Collection<UUID> sessionIds) {
        if (sessionIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, ChangeAnnouncement> standing = new HashMap<>();
        for (ChangeAnnouncement announcement
                : announcements.findBySessionIdInOrderByCreatedAt(List.copyOf(sessionIds))) {
            if (announcement.getStatus() != AnnouncementStatus.WITHDRAWN) {
                standing.put(announcement.getSessionId(), announcement);
            }
        }
        return standing;
    }
}
