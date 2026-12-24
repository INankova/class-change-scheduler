package com.classchange.notification;

import java.time.Instant;
import java.util.Locale;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "suppressed_address")
public class SuppressedAddress {

    @Id
    private String address;

    @Column(nullable = false)
    private String reason;

    @Column(nullable = false)
    private Instant since;

    protected SuppressedAddress() {
    }

    private SuppressedAddress(String address, String reason, Instant since) {
        this.address = address;
        this.reason = reason;
        this.since = since;
    }

    static SuppressedAddress refused(String address, String reason, Instant at) {
        return new SuppressedAddress(asKey(address), reason, at);
    }

    static String asKey(String address) {
        return address.trim().toLowerCase(Locale.ROOT);
    }

    public String getAddress() {
        return address;
    }

    public String getReason() {
        return reason;
    }

    public Instant getSince() {
        return since;
    }
}
