package com.classchange.identity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "student_group")
public class StudentGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String code;

    @Column(name = "term_id", nullable = false)
    private UUID termId;

    @Column(name = "nominal_size", nullable = false)
    private int nominalSize;

    protected StudentGroup() {
    }

    public StudentGroup(String code, UUID termId, int nominalSize) {
        this.code = code;
        this.termId = termId;
        this.nominalSize = nominalSize;
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public UUID getTermId() {
        return termId;
    }

    public int getNominalSize() {
        return nominalSize;
    }
}
