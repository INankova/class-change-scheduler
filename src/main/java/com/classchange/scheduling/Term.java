package com.classchange.scheduling;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashSet;
import java.util.Set;
import java.time.ZoneId;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "term")
public class Term {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(name = "zone_id", nullable = false, length = 64)
    private String zoneId;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "teaching_from", nullable = false)
    private LocalTime teachingFrom;

    @Column(name = "teaching_to", nullable = false)
    private LocalTime teachingTo;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "term_period_start", joinColumns = @JoinColumn(name = "term_id"))
    @Column(name = "starts_at", nullable = false)
    private Set<LocalTime> periodStarts = new LinkedHashSet<>();

    protected Term() {
    }

    public Term(String name, ZoneId campusZone, LocalDate startDate, LocalDate endDate) {
        this(name, campusZone, startDate, endDate, LocalTime.of(8, 0), LocalTime.of(20, 0));
    }

    public Term(String name, ZoneId campusZone, LocalDate startDate, LocalDate endDate,
                LocalTime teachingFrom, LocalTime teachingTo) {
        this.teachingFrom = teachingFrom;
        this.teachingTo = teachingTo;
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("term ends before it starts: " + startDate + " to " + endDate);
        }
        this.name = name;
        this.zoneId = campusZone.getId();
        this.startDate = startDate;
        this.endDate = endDate;
    }

    public ZoneId getCampusZone() {
        return ZoneId.of(zoneId);
    }

    public LocalDate localDateOf(Instant instant) {
        return instant.atZone(getCampusZone()).toLocalDate();
    }

    public boolean covers(LocalDate date) {
        return !date.isBefore(startDate) && !date.isAfter(endDate);
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void schedulePeriodsAt(Set<LocalTime> starts) {
        periodStarts = new LinkedHashSet<>(starts);
    }

    public Set<LocalTime> getPeriodStarts() {
        return Set.copyOf(periodStarts);
    }

    public LocalTime getTeachingFrom() {
        return teachingFrom;
    }

    public LocalTime getTeachingTo() {
        return teachingTo;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }
}
