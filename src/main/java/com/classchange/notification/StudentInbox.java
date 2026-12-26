package com.classchange.notification;

import java.time.Clock;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class StudentInbox {

    private final NotificationRepository notices;
    private final ObjectMapper json;
    private final String from;
    private final Clock clock;

    StudentInbox(NotificationRepository notices, ObjectMapper json,
                 @Value("${classchange.notification.from}") String from, Clock clock) {
        this.notices = notices;
        this.json = json;
        this.from = from;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<InboxItem> of(UUID studentId, boolean unreadOnly, Pageable page) {
        Page<Notification> found = unreadOnly
                ? notices.findByRecipientStudentIdAndReadAtIsNullAndWithdrawnAtIsNullOrderByCreatedAtDesc(
                        studentId, page)
                : notices.findByRecipientStudentIdAndWithdrawnAtIsNullOrderByCreatedAtDesc(studentId, page);
        return found.map(this::describe);
    }

    @Transactional(readOnly = true)
    public Map<UUID, InboxItem> whatTheyWereTold(UUID studentId,
                                                 Collection<UUID> announcementIds) {
        if (announcementIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, InboxItem> told = new HashMap<>();
        for (Notification notice : notices
                .findByRecipientStudentIdAndAnnouncementIdInAndWithdrawnAtIsNull(studentId,
                        announcementIds)) {
            told.put(notice.getAnnouncementId(), describe(notice));
        }
        return told;
    }

    @Transactional(readOnly = true)
    public long unreadCount(UUID studentId) {
        return notices.countByRecipientStudentIdAndReadAtIsNullAndWithdrawnAtIsNull(studentId);
    }

    @Transactional
    public InboxItem open(UUID studentId, UUID notificationId) {
        Notification notice = mine(studentId, notificationId);
        notice.markReadAt(clock.instant());
        return describe(notices.saveAndFlush(notice));
    }

    @Transactional
    public InboxItem acknowledge(UUID studentId, UUID notificationId) {
        Notification notice = mine(studentId, notificationId);
        notice.acknowledgeAt(clock.instant());
        return describe(notices.saveAndFlush(notice));
    }

    @Transactional(readOnly = true)
    public Optional<CalendarFile> calendarFor(UUID studentId, UUID notificationId) {
        Notification notice = mine(studentId, notificationId);
        NoticePayload facts = json.readValue(notice.getPayload(), NoticePayload.class);
        return NoticeCalendar.of(notice.getKind(), facts, NoticeCalendar.domainOf(from),
                        clock.instant())
                .map(ics -> new CalendarFile(NoticeCalendar.nameFor(facts), ics));
    }

    private Notification mine(UUID studentId, UUID notificationId) {
        return notices.findByIdAndRecipientStudentIdAndWithdrawnAtIsNull(notificationId, studentId)
                .orElseThrow(() -> new UnknownNotificationException(notificationId));
    }

    private InboxItem describe(Notification notice) {
        NoticePayload facts = json.readValue(notice.getPayload(), NoticePayload.class);
        return new InboxItem(notice.getId(), notice.getKind(),
                facts.sessionId() == null ? null : UUID.fromString(facts.sessionId()),
                facts.courseCode(), facts.courseTitle(), facts.localDate(),
                facts.localStartTime(), facts.localEndTime(), facts.zoneId(), facts.roomCode(),
                facts.reason(), facts.instructorMessage(), notice.getCreatedAt(),
                notice.getReadAt(), notice.getAcknowledgedAt(), facts.movedTo(),
                NoticeCalendar.isThereOneFor(notice.getKind(), facts));
    }
}
