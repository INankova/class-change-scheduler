package com.classchange.notification;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "notification_delivery")
public class NotificationDelivery {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "notification_id", nullable = false)
    private UUID notificationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private DeliveryChannel channel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private DeliveryStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "provider_message_id")
    private String providerMessageId;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(nullable = false)
    private boolean reminder;

    protected NotificationDelivery() {
    }

    private NotificationDelivery(UUID notificationId, DeliveryChannel channel, DeliveryStatus status,
                                 int attempts, Instant lastAttemptAt, Instant nextAttemptAt) {
        this.notificationId = notificationId;
        this.channel = channel;
        this.status = status;
        this.attempts = attempts;
        this.lastAttemptAt = lastAttemptAt;
        this.nextAttemptAt = nextAttemptAt;
    }

    static NotificationDelivery inAppAlreadyThere(UUID notificationId, Instant at) {
        return new NotificationDelivery(notificationId, DeliveryChannel.IN_APP, DeliveryStatus.SENT,
                1, at, null);
    }

    static NotificationDelivery emailWaiting(UUID notificationId, Instant dueAt) {
        return new NotificationDelivery(notificationId, DeliveryChannel.EMAIL,
                DeliveryStatus.PENDING, 0, null, dueAt);
    }

    static NotificationDelivery emailNotWorthSending(UUID notificationId, String reason) {
        NotificationDelivery dead = new NotificationDelivery(notificationId, DeliveryChannel.EMAIL,
                DeliveryStatus.SUPPRESSED, 0, null, null);
        dead.failureReason = reason;
        return dead;
    }

    void remindAgain(Instant dueAt) {
        status = DeliveryStatus.PENDING;
        attempts = 0;
        nextAttemptAt = dueAt;
        failureReason = null;
        reminder = true;
    }

    void sent(Instant at) {
        status = DeliveryStatus.SENT;
        attempts = attempts + 1;
        lastAttemptAt = at;
        nextAttemptAt = null;
    }

    void failedButWillBeTriedAgain(Instant at, Instant retryAt, String reason) {
        attempts = attempts + 1;
        lastAttemptAt = at;
        nextAttemptAt = retryAt;
        failureReason = reason;
    }

    void givenUpOn(Instant at, String reason) {
        status = DeliveryStatus.FAILED;
        attempts = attempts + 1;
        lastAttemptAt = at;
        nextAttemptAt = null;
        failureReason = reason;
    }

    void bounced(Instant at, String reason) {
        status = DeliveryStatus.BOUNCED;
        attempts = attempts + 1;
        lastAttemptAt = at;
        nextAttemptAt = null;
        failureReason = reason;
    }

    void suppress() {
        status = DeliveryStatus.SUPPRESSED;
        nextAttemptAt = null;
    }

    public UUID getId() {
        return id;
    }

    public UUID getNotificationId() {
        return notificationId;
    }

    public DeliveryChannel getChannel() {
        return channel;
    }

    public DeliveryStatus getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getLastAttemptAt() {
        return lastAttemptAt;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public boolean isReminder() {
        return reminder;
    }
}
