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
    private final Backoff backoff;
    private final Clock clock;

    DeliveryAttempt(NotificationDeliveryRepository deliveries, EmailSender sender, Backoff backoff,
                    Clock clock) {
        this.deliveries = deliveries;
        this.sender = sender;
        this.backoff = backoff;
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
        } catch (EmailRefusedForeverException e) {
            waiting.forEach(delivery -> delivery.bounced(now, e.getMessage()));
            log.error("{} will not take email, so {} notice(s) stop here: {}", e.getAddress(),
                    waiting.size(), e.getMessage());
        } catch (RuntimeException e) {
            waiting.forEach(delivery -> tryAgainOrStop(delivery, now, e.getMessage()));
            log.warn("email covering {} notice(s) did not go out: {}", waiting.size(),
                    e.getMessage());
        }
        deliveries.saveAllAndFlush(waiting);
    }

    private void tryAgainOrStop(NotificationDelivery delivery, Instant now, String reason) {
        int attemptsIncludingThisOne = delivery.getAttempts() + 1;
        backoff.nextAttempt(attemptsIncludingThisOne, now).ifPresentOrElse(
                retryAt -> delivery.failedButWillBeTriedAgain(now, retryAt, reason),
                () -> {
                    delivery.givenUpOn(now, reason);
                    log.error("notice {} was not emailed after {} attempts, giving up: {}",
                            delivery.getNotificationId(), attemptsIncludingThisOne, reason);
                });
    }
}
