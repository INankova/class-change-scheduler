package com.classchange.notification;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationDeliveryRepository extends JpaRepository<NotificationDelivery, UUID> {

    List<NotificationDelivery> findByNotificationIdOrderByChannel(UUID notificationId);

    List<NotificationDelivery> findByNotificationIdInAndChannelAndStatus(
            Collection<UUID> notificationIds, DeliveryChannel channel, DeliveryStatus status);

    List<NotificationDelivery> findByNotificationIdInAndChannel(
            Collection<UUID> notificationIds, DeliveryChannel channel);

    List<NotificationDelivery> findByChannelAndStatusAndNextAttemptAtLessThanEqual(
            DeliveryChannel channel, DeliveryStatus status, Instant due);
}
