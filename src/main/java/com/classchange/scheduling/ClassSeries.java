package com.classchange.scheduling;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

@Entity
@Table(name = "class_series")
public class ClassSeries {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "course_id", nullable = false)
    private UUID courseId;

    @Column(name = "instructor_id", nullable = false)
    private UUID instructorId;

    @Column(name = "term_id", nullable = false)
    private UUID termId;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_of_week", nullable = false, length = 16)
    private DayOfWeek dayOfWeek;

    @Column(name = "local_start_time", nullable = false)
    private LocalTime localStartTime;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Column(name = "default_room_id")
    private UUID defaultRoomId;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "class_series_group", joinColumns = @JoinColumn(name = "series_id"))
    @Column(name = "group_id", nullable = false)
    private Set<UUID> groupIds = new HashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "class_series_feature", joinColumns = @JoinColumn(name = "series_id"))
    @Column(name = "feature", nullable = false, length = 32)
    @Enumerated(EnumType.STRING)
    private Set<RoomFeature> requiredFeatures = new HashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "class_series_preferred_feature",
            joinColumns = @JoinColumn(name = "series_id"))
    @Column(name = "feature", nullable = false, length = 32)
    @Enumerated(EnumType.STRING)
    private Set<RoomFeature> preferredFeatures = new HashSet<>();

    protected ClassSeries() {
    }

    public ClassSeries(UUID courseId, UUID instructorId, UUID termId, DayOfWeek dayOfWeek,
                       LocalTime localStartTime, Duration duration, UUID defaultRoomId,
                       Set<UUID> groupIds, Set<RoomFeature> requiredFeatures) {
        if (duration.isZero() || duration.isNegative()) {
            throw new IllegalArgumentException("a class must last longer than nothing: " + duration);
        }
        if (groupIds.isEmpty()) {
            throw new IllegalArgumentException("a series with no groups would announce to nobody");
        }
        this.courseId = courseId;
        this.instructorId = instructorId;
        this.termId = termId;
        this.dayOfWeek = dayOfWeek;
        this.localStartTime = localStartTime;
        this.durationMinutes = Math.toIntExact(duration.toMinutes());
        this.defaultRoomId = defaultRoomId;
        this.groupIds = new HashSet<>(groupIds);
        this.requiredFeatures = new HashSet<>(requiredFeatures);
    }

    public Duration getDuration() {
        return Duration.ofMinutes(durationMinutes);
    }

    public UUID getId() {
        return id;
    }

    public UUID getCourseId() {
        return courseId;
    }

    public UUID getInstructorId() {
        return instructorId;
    }

    public UUID getTermId() {
        return termId;
    }

    public DayOfWeek getDayOfWeek() {
        return dayOfWeek;
    }

    public LocalTime getLocalStartTime() {
        return localStartTime;
    }

    public UUID getDefaultRoomId() {
        return defaultRoomId;
    }

    public Set<UUID> getGroupIds() {
        return Set.copyOf(groupIds);
    }

    public void prefers(Set<RoomFeature> features) {
        this.preferredFeatures = new HashSet<>(features);
    }

    public Set<RoomFeature> getRequiredFeatures() {
        return Set.copyOf(requiredFeatures);
    }

    public Set<RoomFeature> getPreferredFeatures() {
        return Set.copyOf(preferredFeatures);
    }
}
