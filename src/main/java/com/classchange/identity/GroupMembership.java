package com.classchange.identity;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "group_membership")
public class GroupMembership {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id", nullable = false)
    private StudentGroup group;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    protected GroupMembership() {
    }

    public GroupMembership(Student student, StudentGroup group, LocalDate validFrom, LocalDate lastDayOfMembership) {
        this.student = student;
        this.group = group;
        this.validFrom = validFrom;
        this.validTo = lastDayOfMembership;
    }

    public boolean isActiveOn(LocalDate date) {
        return !date.isBefore(validFrom) && (validTo == null || !date.isAfter(validTo));
    }

    public UUID getId() {
        return id;
    }

    public Student getStudent() {
        return student;
    }

    public StudentGroup getGroup() {
        return group;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getLastDayOfMembership() {
        return validTo;
    }
}
