package com.classchange.identity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "instructor")
public class Instructor {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "max_daily_contact_hours", nullable = false)
    private int maxDailyContactHours;

    protected Instructor() {
    }

    public Instructor(String email, int maxDailyContactHours) {
        this.email = email;
        this.maxDailyContactHours = maxDailyContactHours;
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public int getMaxDailyContactHours() {
        return maxDailyContactHours;
    }
}
