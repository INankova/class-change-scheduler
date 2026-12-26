package com.classchange.announcement;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "announcement_journal")
public class JournalEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "announcement_id", nullable = false, updatable = false)
    private UUID announcementId;

    @Column(name = "actor_instructor_id", nullable = false, updatable = false)
    private UUID actorInstructorId;

    @Column(name = "session_id", nullable = false, updatable = false)
    private UUID sessionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "change_type", nullable = false, length = 32, updatable = false)
    private ChangeType changeType;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "student_count", nullable = false, updatable = false)
    private int studentCount;

    @Column(name = "group_count", nullable = false, updatable = false)
    private int groupCount;

    @Column(name = "notification_count", nullable = false, updatable = false)
    private int notificationCount;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "student_ids", nullable = false, updatable = false)
    private UUID[] studentIds;

    protected JournalEntry() {
    }

    JournalEntry(ChangeAnnouncement announcement, List<UUID> studentIds, int groupCount,
                 int notificationCount, Instant recordedAt) {
        this.announcementId = announcement.getId();
        this.actorInstructorId = announcement.getActorInstructorId();
        this.sessionId = announcement.getSessionId();
        this.changeType = announcement.getType();
        this.recordedAt = recordedAt;
        this.studentCount = studentIds.size();
        this.groupCount = groupCount;
        this.notificationCount = notificationCount;
        this.studentIds = studentIds.toArray(UUID[]::new);
    }

    public UUID getId() {
        return id;
    }

    public UUID getAnnouncementId() {
        return announcementId;
    }

    public UUID getActorInstructorId() {
        return actorInstructorId;
    }

    public UUID getSessionId() {
        return sessionId;
    }

    public ChangeType getChangeType() {
        return changeType;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public int getStudentCount() {
        return studentCount;
    }

    public int getGroupCount() {
        return groupCount;
    }

    public int getNotificationCount() {
        return notificationCount;
    }

    public List<UUID> whoItReached() {
        return List.of(studentIds);
    }
}
