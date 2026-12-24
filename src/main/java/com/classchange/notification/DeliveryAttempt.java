package com.classchange.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeliveryAttempt {

    private static final Logger log = LoggerFactory.getLogger(DeliveryAttempt.class);

    private final NotificationDeliveryRepository deliveries;
    private final EmailSender sender;
    private final Clock clock;

    DeliveryAttempt(NotificationDeliveryRepository deliveries, EmailSender sender, Clock clock) {
        this.deliveries = deliveries;
        this.sender = sender;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void of(List<UUID> deliveryIds) {
        List<NotificationDelivery> waiting = deliveries.findAllById(deliveryIds).stream()
                .filter(delivery -> delivery.getStatus() == DeliveryStatus.PENDING)
                .toList();
        if (waiting.isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        try {
            sender.send(waiting.stream().map(NotificationDelivery::getNotificationId).toList());
            waiting.forEach(delivery -> delivery.sent(now));
        } catch (RuntimeException e) {
            waiting.forEach(delivery -> delivery.attemptFailed(now));
            log.warn("email covering {} notice(s) did not go out: {}", waiting.size(),
                    e.getMessage());
        }
        deliveries.saveAllAndFlush(waiting);
    }
}
