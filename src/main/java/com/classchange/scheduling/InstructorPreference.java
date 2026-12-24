package com.classchange.scheduling;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "instructor_preference")
public class InstructorPreference {

    @Id
    private UUID id;

    @Column(name = "instructor_id", nullable = false)
    private UUID instructorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_of_week", nullable = false)
    private DayOfWeek dayOfWeek;

    @Column(name = "from_local_time", nullable = false)
    private LocalTime fromLocalTime;

    @Column(name = "to_local_time", nullable = false)
    private LocalTime toLocalTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PreferenceKind kind;

    protected InstructorPreference() {
    }

    public InstructorPreference(UUID instructorId, DayOfWeek dayOfWeek, LocalTime fromLocalTime,
                                LocalTime toLocalTime, PreferenceKind kind) {
        if (!toLocalTime.isAfter(fromLocalTime)) {
            throw new IllegalArgumentException(
                    "a preference must end after it starts: " + fromLocalTime + " to " + toLocalTime);
        }
        this.id = UUID.randomUUID();
        this.instructorId = instructorId;
        this.dayOfWeek = dayOfWeek;
        this.fromLocalTime = fromLocalTime;
        this.toLocalTime = toLocalTime;
        this.kind = kind;
    }

    public UUID getId() {
        return id;
    }

    public UUID getInstructorId() {
        return instructorId;
    }

    public DayOfWeek getDayOfWeek() {
        return dayOfWeek;
    }

    public LocalTime getFromLocalTime() {
        return fromLocalTime;
    }

    public LocalTime getToLocalTime() {
        return toLocalTime;
    }

    public PreferenceKind getKind() {
        return kind;
    }
}
