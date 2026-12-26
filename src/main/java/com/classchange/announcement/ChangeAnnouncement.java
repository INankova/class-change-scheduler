package com.classchange.announcement;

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
@Table(name = "change_announcement")
public class ChangeAnnouncement {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ChangeType type;

    @Column(name = "session_id", nullable = false)
    private UUID sessionId;

    @Column(name = "actor_instructor_id", nullable = false)
    private UUID actorInstructorId;

    @Column(nullable = false, length = 64)
    private String reason;

    @Column(name = "instructor_message")
    private String instructorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "notified_at")
    private Instant notifiedAt;

    @Column(name = "undo_deadline")
    private Instant undoDeadline;

    @Column(name = "makeup_hold_until")
    private Instant makeupHoldUntil;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AnnouncementStatus status;

    @Column(name = "affected_student_count", nullable = false)
    private int affectedStudentCount;

    @Column(name = "cover_instructor_id")
    private UUID coverInstructorId;

    @Column(name = "new_starts_at")
    private Instant newStartsAt;

    @Column(name = "new_room_id")
    private UUID newRoomId;

    @Column(name = "origin_session_id")
    private UUID originSessionId;

    @Column(name = "last_reminded_at")
    private Instant lastRemindedAt;

    @Column(name = "auto_reminded_at")
    private Instant autoRemindedAt;

    protected ChangeAnnouncement() {
    }

    ChangeAnnouncement(AnnounceChange change, int affectedStudentCount, Instant createdAt) {
        if (affectedStudentCount <= 0) {
            throw new IllegalArgumentException("an announcement that reaches nobody is not an announcement");
        }
        this.type = change.type();
        this.sessionId = change.sessionId();
        this.actorInstructorId = change.actorInstructorId();
        this.reason = change.reason();
        this.instructorMessage = change.instructorMessage();
        this.coverInstructorId = change.coverInstructorId();
        this.newStartsAt = change.newStartsAt();
        this.newRoomId = change.newRoomId();
        this.originSessionId = change.originSessionId();
        this.affectedStudentCount = affectedStudentCount;
        this.createdAt = createdAt;
        this.status = AnnouncementStatus.DRAFT;
    }

    void awaitMakeup(Instant until) {
        this.status = AnnouncementStatus.AWAITING_MAKEUP;
        this.makeupHoldUntil = until;
    }

    void notified(Instant at, Instant undoUntil) {
        if (!undoUntil.isAfter(at)) {
            throw new IllegalArgumentException("an undo window that has already closed is not a window");
        }
        this.status = AnnouncementStatus.NOTIFIED;
        this.notifiedAt = at;
        this.undoDeadline = undoUntil;
    }

    void remindedAt(Instant at, boolean automatic) {
        this.lastRemindedAt = at;
        if (automatic) {
            this.autoRemindedAt = at;
        }
    }

    void withdrawn() {
        status = AnnouncementStatus.WITHDRAWN;
    }

    public Instant getLastRemindedAt() {
        return lastRemindedAt;
    }

    Instant getAutoRemindedAt() {
        return autoRemindedAt;
    }

    public UUID getId() {
        return id;
    }

    Instant getNewStartsAt() {
        return newStartsAt;
    }

    UUID getNewRoomId() {
        return newRoomId;
    }

    public ChangeType getType() {
        return type;
    }

    public UUID getSessionId() {
        return sessionId;
    }

    public UUID getActorInstructorId() {
        return actorInstructorId;
    }

    public String getReason() {
        return reason;
    }

    public String getInstructorMessage() {
        return instructorMessage;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getNotifiedAt() {
        return notifiedAt;
    }

    public Instant getUndoDeadline() {
        return undoDeadline;
    }

    public Instant getMakeupHoldUntil() {
        return makeupHoldUntil;
    }

    public AnnouncementStatus getStatus() {
        return status;
    }

    public int getAffectedStudentCount() {
        return affectedStudentCount;
    }

    public UUID getCoverInstructorId() {
        return coverInstructorId;
    }
}
