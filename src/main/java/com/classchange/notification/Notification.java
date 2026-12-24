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
@Table(name = "notification")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "announcement_id", nullable = false)
    private UUID announcementId;

    @Column(name = "recipient_student_id")
    private UUID recipientStudentId;

    @Column(name = "recipient_instructor_id")
    private UUID recipientInstructorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private NotificationKind kind;

    @Column(nullable = false)
    private String payload;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "acknowledged_at")
    private Instant acknowledgedAt;

    @Column(name = "withdrawn_at")
    private Instant withdrawnAt;

    protected Notification() {
    }

    private Notification(UUID announcementId, UUID studentId, UUID instructorId,
                         NotificationKind kind, String payload, Instant createdAt) {
        this.announcementId = announcementId;
        this.recipientStudentId = studentId;
        this.recipientInstructorId = instructorId;
        this.kind = kind;
        this.payload = payload;
        this.createdAt = createdAt;
    }

    static Notification forStudent(UUID announcementId, UUID studentId, NotificationKind kind,
                                   String payload, Instant createdAt) {
        return new Notification(announcementId, studentId, null, kind, payload, createdAt);
    }

    static Notification forInstructor(UUID announcementId, UUID instructorId, NotificationKind kind,
                                      String payload, Instant createdAt) {
        return new Notification(announcementId, null, instructorId, kind, payload, createdAt);
    }

    public UUID getId() {
        return id;
    }

    public UUID getAnnouncementId() {
        return announcementId;
    }

    UUID recipient() {
        return recipientStudentId != null ? recipientStudentId : recipientInstructorId;
    }

    public UUID getRecipientStudentId() {
        return recipientStudentId;
    }

    public UUID getRecipientInstructorId() {
        return recipientInstructorId;
    }

    public NotificationKind getKind() {
        return kind;
    }

    public String getPayload() {
        return payload;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getReadAt() {
        return readAt;
    }

    void withdrawAt(Instant at) {
        if (withdrawnAt == null) {
            withdrawnAt = at;
        }
    }

    void markReadAt(Instant at) {
        if (readAt == null) {
            readAt = at;
        }
    }

    void acknowledgeAt(Instant at) {
        if (acknowledgedAt == null) {
            acknowledgedAt = at;
        }
    }

    public Instant getAcknowledgedAt() {
        return acknowledgedAt;
    }

    public Instant getWithdrawnAt() {
        return withdrawnAt;
    }
}
