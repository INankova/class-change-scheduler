package com.classchange.notification;

import java.time.Clock;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class StudentInbox {

    private final NotificationRepository notices;
    private final ObjectMapper json;
    private final Clock clock;

    StudentInbox(NotificationRepository notices, ObjectMapper json, Clock clock) {
        this.notices = notices;
        this.json = json;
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

    private Notification mine(UUID studentId, UUID notificationId) {
        return notices.findByIdAndRecipientStudentIdAndWithdrawnAtIsNull(notificationId, studentId)
                .orElseThrow(() -> new UnknownNotificationException(notificationId));
    }

    private InboxItem describe(Notification notice) {
        NoticePayload facts = json.readValue(notice.getPayload(), NoticePayload.class);
        return new InboxItem(notice.getId(), notice.getKind(), facts.courseCode(),
                facts.courseTitle(), facts.localDate(), facts.localStartTime(), facts.zoneId(),
                facts.roomCode(), facts.reason(), facts.instructorMessage(), notice.getCreatedAt(),
                notice.getReadAt(), notice.getAcknowledgedAt(), facts.movedTo());
    }
}
