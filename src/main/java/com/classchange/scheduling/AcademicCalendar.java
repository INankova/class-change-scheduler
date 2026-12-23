package com.classchange.scheduling;

import java.time.LocalDate;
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
@Table(name = "academic_calendar")
public class AcademicCalendar {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "term_id", nullable = false)
    private UUID termId;

    @Column(name = "calendar_date", nullable = false)
    private LocalDate date;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private DayKind kind;

    protected AcademicCalendar() {
    }

    public AcademicCalendar(UUID termId, LocalDate date, DayKind kind) {
        this.termId = termId;
        this.date = date;
        this.kind = kind;
    }

    public boolean isTeachingDay() {
        return kind == DayKind.TEACHING;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTermId() {
        return termId;
    }

    public LocalDate getDate() {
        return date;
    }

    public DayKind getKind() {
        return kind;
    }
}
