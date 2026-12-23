package com.classchange.notification;

import java.time.Clock;
import java.time.Instant;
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
    public void of(UUID deliveryId) {
        NotificationDelivery delivery = deliveries.findById(deliveryId).orElse(null);
        if (delivery == null || delivery.getStatus() != DeliveryStatus.PENDING) {
            return;
        }
        Instant now = clock.instant();
        try {
            sender.send(delivery.getNotificationId());
            delivery.sent(now);
        } catch (RuntimeException e) {
            delivery.attemptFailed(now);
            log.warn("email for notification {} did not go out: {}", delivery.getNotificationId(),
                    e.getMessage());
        }
        deliveries.saveAndFlush(delivery);
    }
}
