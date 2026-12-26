package com.classchange.scheduling;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "class_session")
public class ClassSession {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "series_id", nullable = false)
    private UUID seriesId;

    @Column(name = "instructor_id", nullable = false)
    private UUID instructorId;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(name = "local_date", nullable = false)
    private LocalDate localDate;

    @Column(name = "local_start_time", nullable = false)
    private LocalTime localStartTime;

    @Column(name = "zone_id", nullable = false, length = 64)
    private String zoneId;

    @Column(name = "room_booking_id")
    private UUID roomBookingId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SessionStatus status;

    @Column(name = "origin_session_id")
    private UUID originSessionId;

    @Version
    private Long version;

    protected ClassSession() {
    }

    public ClassSession(UUID seriesId, UUID instructorId, ZonedDateTime start, ZonedDateTime end,
                        UUID roomBookingId, SessionStatus status) {
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("a session must end after it starts: " + start + " to " + end);
        }
        this.seriesId = seriesId;
        this.instructorId = instructorId;
        this.startsAt = start.toInstant();
        this.endsAt = end.toInstant();
        this.localDate = start.toLocalDate();
        this.localStartTime = start.toLocalTime();
        this.zoneId = start.getZone().getId();
        this.roomBookingId = roomBookingId;
        this.status = status;
    }

    public static ClassSession makeupOf(UUID originSessionId, UUID seriesId, UUID instructorId,
                                        ZonedDateTime start, ZonedDateTime end,
                                        UUID roomBookingId) {
        if (originSessionId == null) {
            throw new IllegalArgumentException("a make-up session must say what it makes up for");
        }
        ClassSession makeup = new ClassSession(seriesId, instructorId, start, end, roomBookingId,
                SessionStatus.MAKEUP);
        makeup.originSessionId = originSessionId;
        return makeup;
    }

    public void cancelled() {
        this.status = SessionStatus.CANCELLED;
    }

    public ZonedDateTime getStart() {
        return startsAt.atZone(ZoneId.of(zoneId));
    }

    public ZonedDateTime getEnd() {
        return endsAt.atZone(ZoneId.of(zoneId));
    }

    public UUID getId() {
        return id;
    }

    public UUID getSeriesId() {
        return seriesId;
    }

    public UUID getInstructorId() {
        return instructorId;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public Instant getEndsAt() {
        return endsAt;
    }

    public LocalDate getLocalDate() {
        return localDate;
    }

    public LocalTime getLocalStartTime() {
        return localStartTime;
    }

    public String getZoneId() {
        return zoneId;
    }

    public UUID getRoomBookingId() {
        return roomBookingId;
    }

    public SessionStatus getStatus() {
        return status;
    }

    public UUID getOriginSessionId() {
        return originSessionId;
    }
}
