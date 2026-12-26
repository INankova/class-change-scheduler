package com.classchange.notification;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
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
        List<Notification> told = standing(
                notices.findByAnnouncementIdOrderByCreatedAt(announcementId));
        DeliveryTally tally = tally(told, List.of(announcementId)).get(announcementId);

        return new DeliveryReport(tally.notified(), tally.read(), tally.acknowledged(),
                tally.emailFailed(), tally.emailNotSent(), stillUnread(told),
                whoCouldNotBeEmailed(told));
    }

    @Transactional(readOnly = true)
    public Map<UUID, DeliveryTally> tallies(Collection<UUID> announcementIds) {
        if (announcementIds.isEmpty()) {
            return Map.of();
        }
        return tally(standing(notices.findByAnnouncementIdInOrderByCreatedAt(announcementIds)),
                announcementIds);
    }

    private Map<UUID, DeliveryTally> tally(List<Notification> told, Collection<UUID> announcements) {
        Map<UUID, UUID> announcementOf = told.stream()
                .collect(Collectors.toMap(Notification::getId, Notification::getAnnouncementId));
        Map<UUID, Integer> failed = new HashMap<>();
        Map<UUID, Integer> dead = new HashMap<>();
        deliveries.findByNotificationIdInAndChannel(announcementOf.keySet(), DeliveryChannel.EMAIL)
                .forEach(delivery -> {
                    UUID announcement = announcementOf.get(delivery.getNotificationId());
                    if (failed(delivery)) {
                        failed.merge(announcement, 1, Integer::sum);
                    } else if (knownToBeDead(delivery)) {
                        dead.merge(announcement, 1, Integer::sum);
                    }
                });

        Map<UUID, List<Notification>> byAnnouncement = told.stream()
                .collect(Collectors.groupingBy(Notification::getAnnouncementId));
        Map<UUID, DeliveryTally> tallies = new HashMap<>();
        announcements.forEach(announcement -> {
            List<Notification> its = byAnnouncement.getOrDefault(announcement, List.of());
            tallies.put(announcement, new DeliveryTally(its.size(),
                    howMany(its, notice -> notice.getReadAt() != null),
                    howMany(its, notice -> notice.getAcknowledgedAt() != null),
                    failed.getOrDefault(announcement, 0),
                    dead.getOrDefault(announcement, 0)));
        });
        return Map.copyOf(tallies);
    }

    private static List<Notification> standing(List<Notification> notices) {
        return notices.stream()
                .filter(notice -> notice.getRecipientStudentId() != null)
                .filter(notice -> notice.getWithdrawnAt() == null)
                .toList();
    }

    private static int howMany(List<Notification> told, Predicate<Notification> what) {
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
        return people(told.stream()
                .filter(notice -> notice.getReadAt() == null)
                .map(Notification::getRecipientStudentId)
                .toList())
                .values().stream()
                .map(student -> new Unread(student.getId(), student.getDisplayName(),
                        student.getEmail()))
                .sorted(Comparator.comparing(Unread::email))
                .toList();
    }

    private List<Failed> whoCouldNotBeEmailed(List<Notification> told) {
        Map<UUID, UUID> recipientOf = told.stream()
                .collect(Collectors.toMap(Notification::getId,
                        Notification::getRecipientStudentId));
        List<NotificationDelivery> wrong = deliveries
                .findByNotificationIdInAndChannel(recipientOf.keySet(), DeliveryChannel.EMAIL)
                .stream()
                .filter(delivery -> failed(delivery) || knownToBeDead(delivery))
                .toList();
        Map<UUID, Student> who = people(wrong.stream()
                .map(delivery -> recipientOf.get(delivery.getNotificationId()))
                .toList());

        return wrong.stream()
                .map(delivery -> couldNotHear(who.get(recipientOf.get(delivery.getNotificationId())),
                        delivery))
                .sorted(Comparator.comparing(Failed::email))
                .toList();
    }

    private static Failed couldNotHear(Student student, NotificationDelivery delivery) {
        return new Failed(student.getId(), student.getDisplayName(), student.getEmail(),
                Objects.requireNonNullElse(delivery.getFailureReason(),
                        "the email could not be delivered"));
    }

    private Map<UUID, Student> people(Collection<UUID> studentIds) {
        return students.findAllById(studentIds).stream()
                .collect(Collectors.toMap(Student::getId, student -> student));
    }
}
