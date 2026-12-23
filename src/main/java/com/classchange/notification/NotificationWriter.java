package com.classchange.notification;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.announcement.events.ChangeAnnounced;
import com.classchange.announcement.events.ChangeFacts;
import com.classchange.announcement.events.MovedTo;
import com.classchange.announcement.events.ChangeWithdrawn;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
class NotificationWriter {

    private final NotificationRepository notices;
    private final NotificationDeliveryRepository deliveries;
    private final ObjectMapper json;
    private final DispatchWindow window;
    private final Clock clock;

    NotificationWriter(NotificationRepository notices, NotificationDeliveryRepository deliveries,
                       ObjectMapper json, DispatchWindow window, Clock clock) {
        this.notices = notices;
        this.deliveries = deliveries;
        this.json = json;
        this.window = window;
        this.clock = clock;
    }

    @EventListener
    void on(ChangeAnnounced announced) {
        Instant now = clock.instant();
        NotificationKind kind = NotificationKind.valueOf(announced.type());
        String payload = render(announced);

        List<Notification> written = new ArrayList<>();
        for (UUID studentId : announced.studentIds()) {
            written.add(Notification.forStudent(announced.announcementId(), studentId, kind,
                    payload, now));
        }
        for (UUID instructorId : receiptsFor(announced)) {
            written.add(Notification.forInstructor(announced.announcementId(), instructorId, kind,
                    payload, now));
        }

        for (Notification notice : notices.saveAllAndFlush(written)) {
            deliveries.save(NotificationDelivery.inAppAlreadyThere(notice.getId(), now));
            deliveries.save(NotificationDelivery.emailWaiting(notice.getId(),
                    window.firstAttempt(now, announced.undoDeadline(), soonest(announced),
                            ZoneId.of(announced.facts().zoneId()))));
        }
        deliveries.flush();
    }

    @EventListener
    void on(ChangeWithdrawn withdrawn) {
        Instant now = clock.instant();
        List<Notification> taken =
                notices.findByAnnouncementIdOrderByCreatedAt(withdrawn.announcementId());
        taken.forEach(notice -> notice.withdrawAt(now));
        notices.saveAllAndFlush(taken);

        List<NotificationDelivery> waiting = deliveries.findByNotificationIdInAndChannelAndStatus(
                taken.stream().map(Notification::getId).toList(), DeliveryChannel.EMAIL,
                DeliveryStatus.PENDING);
        waiting.forEach(NotificationDelivery::suppress);
        deliveries.saveAllAndFlush(waiting);
    }

    private static Set<UUID> receiptsFor(ChangeAnnounced announced) {
        Set<UUID> instructors = new LinkedHashSet<>();
        instructors.add(announced.actorInstructorId());
        if (announced.coverInstructorId() != null) {
            instructors.add(announced.coverInstructorId());
        }
        return instructors;
    }

    private static Instant soonest(ChangeAnnounced announced) {
        Instant original = announced.facts().startsAt();
        MovedTo moved = announced.movedTo();
        return moved == null || original.isBefore(moved.startsAt()) ? original : moved.startsAt();
    }

    private NewTime moved(ChangeAnnounced announced) {
        MovedTo moved = announced.movedTo();
        return moved == null ? null : new NewTime(moved.localDate().toString(),
                moved.localStartTime().toString(), moved.localEndTime().toString(),
                moved.roomCode());
    }

    private String render(ChangeAnnounced announced) {
        ChangeFacts facts = announced.facts();
        return json.writeValueAsString(new NoticePayload(announced.sessionId().toString(),
                announced.revision(), facts.courseCode(), facts.courseTitle(),
                facts.localDate().toString(), facts.localStartTime().toString(),
                facts.localEndTime().toString(), facts.zoneId(), facts.roomCode(),
                announced.reason(), announced.instructorMessage(), moved(announced)));
    }
}
