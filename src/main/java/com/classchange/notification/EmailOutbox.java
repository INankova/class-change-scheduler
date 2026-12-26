package com.classchange.notification;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import java.util.stream.Collectors;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmailOutbox {

    private final NotificationDeliveryRepository deliveries;
    private final NotificationRepository notices;
    private final DeliveryAttempt attempt;
    private final Clock clock;

    EmailOutbox(NotificationDeliveryRepository deliveries, NotificationRepository notices,
                DeliveryAttempt attempt, Clock clock) {
        this.deliveries = deliveries;
        this.notices = notices;
        this.attempt = attempt;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${classchange.notification.dispatch-interval}")
    public void dispatchWhatIsDue() {
        for (List<UUID> together : dueByRecipient().values()) {
            attempt.of(together);
        }
    }

    @Transactional(readOnly = true)
    public Map<Post, List<UUID>> dueByRecipient() {
        List<NotificationDelivery> due = dueDeliveries();
        Map<UUID, UUID> owner = notices
                .findAllById(due.stream().map(NotificationDelivery::getNotificationId).toList())
                .stream()
                .collect(Collectors.toMap(Notification::getId, Notification::recipient));

        Map<Post, List<UUID>> grouped = new LinkedHashMap<>();
        for (NotificationDelivery delivery : due) {
            grouped.computeIfAbsent(
                    new Post(owner.get(delivery.getNotificationId()), delivery.isReminder()),
                    who -> new ArrayList<>()).add(delivery.getId());
        }
        return grouped;
    }

    public record Post(UUID recipient, boolean reminder) {
    }

    @Transactional(readOnly = true)
    public List<UUID> dueNow() {
        return dueDeliveries().stream().map(NotificationDelivery::getId).toList();
    }

    private List<NotificationDelivery> dueDeliveries() {
        return deliveries.findByChannelAndStatusAndNextAttemptAtLessThanEqual(
                DeliveryChannel.EMAIL, DeliveryStatus.PENDING, clock.instant());
    }
}
