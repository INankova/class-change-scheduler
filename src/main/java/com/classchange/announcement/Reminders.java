package com.classchange.announcement;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.ScheduledHour;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Reminders {

    private static final Logger log = LoggerFactory.getLogger(Reminders.class);

    private final ChangeAnnouncementRepository announcements;
    private final ClassSessionRepository sessions;
    private final AnnouncementService service;
    private final Duration lead;
    private final Clock clock;

    Reminders(ChangeAnnouncementRepository announcements, ClassSessionRepository sessions,
              AnnouncementService service,
              @Value("${classchange.notification.reminder-lead}") Duration lead, Clock clock) {
        this.announcements = announcements;
        this.sessions = sessions;
        this.service = service;
        this.lead = lead;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${classchange.notification.reminder-sweep-interval}")
    public void remindAboutWhatIsAboutToHappen() {
        for (UUID announcementId : whatIsDue()) {
            try {
                service.remindAutomatically(announcementId);
            } catch (NothingToRemindAboutException e) {
                log.debug("skipping the reminder for {}: {}", announcementId, e.getMessage());
            }
        }
    }

    @Transactional(readOnly = true)
    public List<UUID> whatIsDue() {
        List<ChangeAnnouncement> waiting = announcements
                .findByStatusAndAutoRemindedAtIsNullOrderByCreatedAt(AnnouncementStatus.NOTIFIED);
        if (waiting.isEmpty()) {
            return List.of();
        }
        Instant now = clock.instant();
        Instant until = now.plus(lead);
        List<ScheduledHour> hours = sessions.describeAll(
                waiting.stream().map(ChangeAnnouncement::getSessionId).toList());

        return waiting.stream()
                .filter(announcement -> hours.stream()
                        .filter(hour -> hour.sessionId().equals(announcement.getSessionId()))
                        .anyMatch(hour -> hour.startsAt().isAfter(now)
                                && !hour.startsAt().isAfter(until)))
                .map(ChangeAnnouncement::getId)
                .toList();
    }
}
