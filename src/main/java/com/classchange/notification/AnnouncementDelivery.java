package com.classchange.notification;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.classchange.identity.Student;
import com.classchange.identity.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnnouncementDelivery {

    private final NotificationRepository notices;
    private final NotificationDeliveryRepository deliveries;
    private final StudentRepository students;

    AnnouncementDelivery(NotificationRepository notices,
                         NotificationDeliveryRepository deliveries, StudentRepository students) {
        this.notices = notices;
        this.deliveries = deliveries;
        this.students = students;
    }

    @Transactional(readOnly = true)
    public DeliveryReport of(UUID announcementId) {
        List<Notification> told = notices.findByAnnouncementIdOrderByCreatedAt(announcementId)
                .stream()
                .filter(notice -> notice.getRecipientStudentId() != null)
                .filter(notice -> notice.getWithdrawnAt() == null)
                .toList();
        List<NotificationDelivery> emails = deliveries.findByNotificationIdInAndChannel(
                told.stream().map(Notification::getId).toList(), DeliveryChannel.EMAIL);

        return new DeliveryReport(told.size(),
                howMany(told, notice -> notice.getReadAt() != null),
                howMany(told, notice -> notice.getAcknowledgedAt() != null),
                (int) emails.stream().filter(AnnouncementDelivery::failed).count(),
                (int) emails.stream().filter(AnnouncementDelivery::knownToBeDead).count(),
                stillUnread(told));
    }

    private static int howMany(List<Notification> told,
                               java.util.function.Predicate<Notification> what) {
        return (int) told.stream().filter(what).count();
    }

    private static boolean failed(NotificationDelivery delivery) {
        return delivery.getStatus() == DeliveryStatus.FAILED
                || delivery.getStatus() == DeliveryStatus.BOUNCED;
    }

    private static boolean knownToBeDead(NotificationDelivery delivery) {
        return delivery.getStatus() == DeliveryStatus.SUPPRESSED
                && delivery.getFailureReason() != null;
    }

    private List<Unread> stillUnread(List<Notification> told) {
        List<UUID> waiting = told.stream()
                .filter(notice -> notice.getReadAt() == null)
                .map(Notification::getRecipientStudentId)
                .toList();
        Map<UUID, String> addresses = students.findAllById(waiting).stream()
                .collect(Collectors.toMap(Student::getId, Student::getEmail));
        return waiting.stream()
                .map(studentId -> new Unread(studentId, addresses.get(studentId)))
                .sorted(Comparator.comparing(Unread::email))
                .toList();
    }
}
