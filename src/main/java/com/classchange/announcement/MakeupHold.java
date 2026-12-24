package com.classchange.announcement;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class MakeupHold {

    private static final Logger log = LoggerFactory.getLogger(MakeupHold.class);

    private final ChangeAnnouncementRepository announcements;
    private final AnnouncementService service;
    private final Clock clock;

    MakeupHold(ChangeAnnouncementRepository announcements, AnnouncementService service,
               Clock clock) {
        this.announcements = announcements;
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${classchange.notification.dispatch-interval}")
    public List<UUID> releaseWhatIsDue() {
        List<UUID> released = new ArrayList<>();
        for (ChangeAnnouncement waiting : dueNow()) {
            try {
                service.releaseHeld(waiting.getId());
                released.add(waiting.getId());
            } catch (RuntimeException e) {
                log.error("announcement {} waited out its make-up hold but could not be told: {}",
                        waiting.getId(), e.getMessage());
            }
        }
        return released;
    }

    private List<ChangeAnnouncement> dueNow() {
        return announcements.findByStatusAndMakeupHoldUntilLessThanEqualOrderByCreatedAt(
                AnnouncementStatus.AWAITING_MAKEUP, clock.instant());
    }
}
