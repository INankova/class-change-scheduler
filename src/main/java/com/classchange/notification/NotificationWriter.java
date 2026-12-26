package com.classchange.notification;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.classchange.announcement.events.ChangeAnnounced;
import com.classchange.announcement.events.ChangeReminded;
import com.classchange.announcement.events.ChangeFacts;
import com.classchange.announcement.events.MovedTo;
import com.classchange.announcement.events.ChangeWithdrawn;
import com.classchange.identity.InstructorRepository;
import com.classchange.identity.StudentRepository;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
class NotificationWriter {

    private final NotificationRepository notices;
    private final NotificationDeliveryRepository deliveries;
    private final SuppressedAddressRepository suppressed;
    private final StudentRepository students;
    private final InstructorRepository instructors;
    private final ObjectMapper json;
    private final DispatchWindow window;
    private final LiveNotices live;
    private final DeliveryMetrics deliveryMetrics;
    private final Clock clock;

    NotificationWriter(NotificationRepository notices, NotificationDeliveryRepository deliveries,
                       SuppressedAddressRepository suppressed, StudentRepository students,
                       InstructorRepository instructors, ObjectMapper json, DispatchWindow window,
                       LiveNotices live, DeliveryMetrics deliveryMetrics, Clock clock) {
        this.deliveryMetrics = deliveryMetrics;
        this.notices = notices;
        this.deliveries = deliveries;
        this.suppressed = suppressed;
        this.students = students;
        this.instructors = instructors;
        this.json = json;
        this.window = window;
        this.live = live;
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
        Set<UUID> receipts = receiptsFor(announced);
        for (UUID instructorId : receipts) {
            written.add(Notification.forInstructor(announced.announcementId(), instructorId, kind,
                    payload, now));
        }

        Map<UUID, String> addresses = addressesOf(announced.studentIds(), receipts);
        Map<String, String> dead = deadAmong(addresses.values());

        List<Notification> saved = notices.saveAllAndFlush(written);
        for (Notification notice : saved) {
            deliveries.save(NotificationDelivery.inAppAlreadyThere(notice.getId(), now));
            deliveries.save(emailFor(notice, addresses, dead, announced, now));
        }
        deliveries.flush();
        tellTheirPhones(saved);
    }

    private NotificationDelivery emailFor(Notification notice, Map<UUID, String> addresses,
                                          Map<String, String> dead, ChangeAnnounced announced,
                                          Instant now) {
        String address = addresses.get(notice.recipient());
        String refusal = address == null ? null : dead.get(SuppressedAddress.asKey(address));
        if (refusal != null) {
            return NotificationDelivery.emailNotWorthSending(notice.getId(), refusal);
        }
        return NotificationDelivery.emailWaiting(notice.getId(),
                window.firstAttempt(now, announced.undoDeadline(), soonest(announced),
                        ZoneId.of(announced.facts().zoneId())));
    }

    private Map<UUID, String> addressesOf(List<UUID> studentIds, Set<UUID> instructorIds) {
        Map<UUID, String> addresses = new LinkedHashMap<>();
        students.findAllById(studentIds)
                .forEach(student -> addresses.put(student.getId(), student.getEmail()));
        instructors.findAllById(instructorIds)
                .forEach(teacher -> addresses.put(teacher.getId(), teacher.getEmail()));
        return addresses;
    }

    private Map<String, String> deadAmong(Collection<String> addresses) {
        List<String> keys = addresses.stream().map(SuppressedAddress::asKey).toList();
        return suppressed.findAllById(keys).stream().collect(Collectors.toMap(
                SuppressedAddress::getAddress, SuppressedAddress::getReason));
    }

    @EventListener
    void on(ChangeReminded reminded) {
        ChangeAnnounced announced = reminded.announced();
        Instant now = clock.instant();
        List<Notification> standing = standingNoticesOf(announced.announcementId());
        Set<UUID> alreadyTold = standing.stream()
                .map(Notification::getRecipientStudentId)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        if (reminded.automatic()) {
            deliveryMetrics.readByTheReminder(standing);
        }
        tellThoseWhoJoinedSince(announced, standing, alreadyTold, now);
        if (reminded.nudgeTheUnread()) {
            Set<UUID> stillAffected = Set.copyOf(announced.studentIds());
            nudge(standing.stream()
                    .filter(notice -> notice.getReadAt() == null)
                    .filter(notice -> stillAffected.contains(notice.getRecipientStudentId()))
                    .toList(), announced, now);
        }
    }

    private void tellThoseWhoJoinedSince(ChangeAnnounced announced, List<Notification> standing,
                                         Set<UUID> alreadyTold, Instant now) {
        List<UUID> newcomers = announced.studentIds().stream()
                .filter(student -> !alreadyTold.contains(student))
                .toList();
        if (newcomers.isEmpty()) {
            return;
        }
        NotificationKind kind = NotificationKind.valueOf(announced.type());
        String payload = standing.isEmpty() ? render(announced) : standing.getFirst().getPayload();
        List<Notification> written = newcomers.stream()
                .map(student -> Notification.forStudent(announced.announcementId(), student, kind,
                        payload, now))
                .toList();

        Map<UUID, String> addresses = addressesOf(newcomers, Set.of());
        Map<String, String> dead = deadAmong(addresses.values());
        List<Notification> saved = notices.saveAllAndFlush(written);
        for (Notification notice : saved) {
            deliveries.save(NotificationDelivery.inAppAlreadyThere(notice.getId(), now));
            deliveries.save(emailFor(notice, addresses, dead, announced, now));
        }
        deliveries.flush();
        tellTheirPhones(saved);
    }

    private void nudge(List<Notification> unread, ChangeAnnounced announced, Instant now) {
        if (unread.isEmpty()) {
            return;
        }
        Instant dueAt = window.firstAttempt(now, announced.undoDeadline(), soonest(announced),
                ZoneId.of(announced.facts().zoneId()));
        List<NotificationDelivery> again = deliveries.findByNotificationIdInAndChannel(
                unread.stream().map(Notification::getId).toList(), DeliveryChannel.EMAIL)
                .stream()
                .filter(NotificationWriter::worthSendingAgain)
                .toList();
        again.forEach(delivery -> delivery.remindAgain(dueAt));
        deliveries.saveAllAndFlush(again);
        tellTheirPhones(unread);
    }

    private static boolean worthSendingAgain(NotificationDelivery delivery) {
        return delivery.getStatus() == DeliveryStatus.SENT
                || delivery.getStatus() == DeliveryStatus.FAILED;
    }

    private List<Notification> standingNoticesOf(UUID announcementId) {
        return notices.findByAnnouncementIdOrderByCreatedAt(announcementId).stream()
                .filter(notice -> notice.getRecipientStudentId() != null)
                .filter(notice -> notice.getWithdrawnAt() == null)
                .toList();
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
        tellTheirPhones(taken);
    }

    private void tellTheirPhones(List<Notification> written) {
        live.tellAll(written.stream()
                .filter(notice -> notice.getRecipientStudentId() != null)
                .map(notice -> new LiveNotice(notice.getRecipientStudentId(), notice.getId()))
                .toList());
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
        return asNewTime(announced.movedTo());
    }

    private static NewTime asNewTime(MovedTo when) {
        return when == null ? null : new NewTime(when.localDate().toString(),
                when.localStartTime().toString(), when.localEndTime().toString(),
                when.roomCode());
    }

    private String render(ChangeAnnounced announced) {
        ChangeFacts facts = announced.facts();
        return json.writeValueAsString(new NoticePayload(announced.sessionId().toString(),
                announced.revision(), facts.courseCode(), facts.courseTitle(),
                facts.localDate().toString(), facts.localStartTime().toString(),
                facts.localEndTime().toString(), facts.zoneId(), facts.roomCode(),
                announced.reason(), announced.instructorMessage(), moved(announced),
                announced.makeupToFollow(), asNewTime(announced.madeUpAt())));
    }
}
