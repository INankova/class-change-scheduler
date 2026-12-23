package com.classchange.notification;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmailOutbox {

    private final NotificationDeliveryRepository deliveries;
    private final DeliveryAttempt attempt;
    private final Clock clock;

    EmailOutbox(NotificationDeliveryRepository deliveries, DeliveryAttempt attempt, Clock clock) {
        this.deliveries = deliveries;
        this.attempt = attempt;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${classchange.notification.dispatch-interval}")
    public void dispatchWhatIsDue() {
        for (UUID deliveryId : dueNow()) {
            attempt.of(deliveryId);
        }
    }

    @Transactional(readOnly = true)
    public List<UUID> dueNow() {
        return deliveries.findByChannelAndStatusAndNextAttemptAtLessThanEqual(
                        DeliveryChannel.EMAIL, DeliveryStatus.PENDING, clock.instant())
                .stream()
                .map(NotificationDelivery::getId)
                .toList();
    }
}
