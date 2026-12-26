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
    private final SuppressedAddressRepository suppressed;
    private final EmailSender sender;
    private final Backoff backoff;
    private final Clock clock;
    private final DeliveryMetrics metrics;

    DeliveryAttempt(NotificationDeliveryRepository deliveries,
                    SuppressedAddressRepository suppressed, EmailSender sender, Backoff backoff,
                    Clock clock, DeliveryMetrics metrics) {
        this.metrics = metrics;
        this.deliveries = deliveries;
        this.suppressed = suppressed;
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
            sender.send(waiting.stream().map(NotificationDelivery::getNotificationId).toList(),
                    waiting.getFirst().isReminder());
            waiting.forEach(delivery -> delivery.sent(now));
            metrics.wentOut(waiting.size());
        } catch (EmailRefusedForeverException e) {
            waiting.forEach(delivery -> delivery.bounced(now, e.getMessage()));
            metrics.cameBackForGood(waiting.size());
            rememberTheDeadAddress(e, now);
            log.error("{} will not take email, so {} notice(s) stop here: {}", e.getAddress(),
                    waiting.size(), e.getMessage());
        } catch (RuntimeException e) {
            waiting.forEach(delivery -> tryAgainOrStop(delivery, now, e.getMessage()));
            log.warn("email covering {} notice(s) did not go out: {}", waiting.size(),
                    e.getMessage());
        }
        deliveries.saveAllAndFlush(waiting);
    }

    private void rememberTheDeadAddress(EmailRefusedForeverException refusal, Instant now) {
        String key = SuppressedAddress.asKey(refusal.getAddress());
        if (!suppressed.existsById(key)) {
            suppressed.save(SuppressedAddress.refused(key, refusal.getMessage(), now));
        }
    }

    private void tryAgainOrStop(NotificationDelivery delivery, Instant now, String reason) {
        int attemptsIncludingThisOne = delivery.getAttempts() + 1;
        backoff.nextAttempt(attemptsIncludingThisOne, now).ifPresentOrElse(
                retryAt -> {
                    delivery.failedButWillBeTriedAgain(now, retryAt, reason);
                    metrics.willBeTriedAgain();
                },
                () -> {
                    delivery.givenUpOn(now, reason);
                    metrics.givenUpOn();
                    log.error("notice {} was not emailed after {} attempts, giving up: {}",
                            delivery.getNotificationId(), attemptsIncludingThisOne, reason);
                });
    }
}
