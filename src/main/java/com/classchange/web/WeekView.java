package com.classchange.web;

import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.classchange.announcement.AnnouncementStatus;
import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.announcement.ChangeAnnouncementRepository;
import com.classchange.announcement.ChangeType;
import com.classchange.notification.AnnouncementDelivery;
import com.classchange.notification.DeliveryTally;
import com.classchange.scheduling.ScheduledHour;
import org.springframework.stereotype.Component;

@Component
class WeekView {

    private final ChangeAnnouncementRepository announcements;
    private final AnnouncementDelivery delivery;

    WeekView(ChangeAnnouncementRepository announcements, AnnouncementDelivery delivery) {
        this.announcements = announcements;
        this.delivery = delivery;
    }

    List<WeekSession> of(List<ScheduledHour> hours) {
        Map<UUID, ChangeAnnouncement> standing = standingFor(hours.stream()
                .map(ScheduledHour::sessionId)
                .toList());
        Map<UUID, DeliveryTally> tallies = delivery.tallies(standing.values().stream()
                .map(ChangeAnnouncement::getId)
                .toList());

        return hours.stream()
                .map(hour -> present(hour, changeOn(standing.get(hour.sessionId()), tallies)))
                .toList();
    }

    private Map<UUID, ChangeAnnouncement> standingFor(List<UUID> sessionIds) {
        Map<UUID, ChangeAnnouncement> standing = new HashMap<>();
        for (ChangeAnnouncement announcement
                : announcements.findBySessionIdInOrderByCreatedAt(sessionIds)) {
            if (announcement.getStatus() != AnnouncementStatus.WITHDRAWN) {
                standing.put(announcement.getSessionId(), announcement);
            }
        }
        return standing;
    }

    private static Change changeOn(ChangeAnnouncement announcement,
                                   Map<UUID, DeliveryTally> tallies) {
        if (announcement == null) {
            return null;
        }
        return new Change(announcement.getId(), announcement.getType(),
                said(announcement.getType()), announcement.getReason(),
                announcement.getStatus() == AnnouncementStatus.AWAITING_MAKEUP,
                notified(announcement, tallies.get(announcement.getId())));
    }

    private static String said(ChangeType type) {
        return switch (type) {
            case ABSENCE -> "You will be away";
            case CANCELLATION -> "Cancelled";
            case RESCHEDULE -> "Moved";
            case MAKEUP_SCHEDULED -> "Make-up for an earlier class";
        };
    }

    private static Notified notified(ChangeAnnouncement announcement, DeliveryTally tally) {
        int told = tally.notified();
        int read = tally.read();
        int unreachable = tally.emailFailed() + tally.emailNotSent();

        if (announcement.getNotifiedAt() == null) {
            return new Notified(Heard.NOT_SENT, "Not sent yet", null, told, read, unreachable);
        }
        if (unreachable > 0) {
            return new Notified(Heard.TROUBLE, unreachable + " of " + told + " could not be emailed",
                    announcement.getNotifiedAt(), told, read, unreachable);
        }
        if (told == 0) {
            return new Notified(Heard.NOBODY_YET, "Nobody to tell",
                    announcement.getNotifiedAt(), told, read, unreachable);
        }
        if (read == 0) {
            return new Notified(Heard.NOBODY_YET, "Nobody has opened it yet",
                    announcement.getNotifiedAt(), told, read, unreachable);
        }
        if (read == told) {
            return new Notified(Heard.EVERYONE, told == 1 ? "The one student has opened it"
                    : "All " + told + " have opened it",
                    announcement.getNotifiedAt(), told, read, unreachable);
        }
        return new Notified(Heard.SOME, read + " of " + told + " have opened it",
                announcement.getNotifiedAt(), told, read, unreachable);
    }

    private static WeekSession present(ScheduledHour hour, Change change) {
        ZoneId zone = ZoneId.of(hour.zoneId());
        return new WeekSession(hour.sessionId(), hour.courseCode(), hour.courseTitle(),
                hour.startsAt(), hour.endsAt(), hour.localDate(), hour.localStartTime(),
                hour.endsAt().atZone(zone).toLocalTime(), hour.zoneId(), hour.status(),
                hour.roomCode(), change);
    }
}
