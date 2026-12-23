package com.classchange.scheduling;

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
@Table(name = "room")
public class Room {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 32)
    private String code;

    @Column(name = "building_id", nullable = false)
    private UUID buildingId;

    @Column(nullable = false)
    private int capacity;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "room_feature", joinColumns = @JoinColumn(name = "room_id"))
    @Column(name = "feature", nullable = false, length = 32)
    @Enumerated(EnumType.STRING)
    private Set<RoomFeature> features = new HashSet<>();

    protected Room() {
    }

    public Room(String code, UUID buildingId, int capacity, Set<RoomFeature> features) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("room " + code + " has capacity " + capacity
                    + "; fix the import rather than letting a room that seats nobody reach the eligible set");
        }
        this.code = code;
        this.buildingId = buildingId;
        this.capacity = capacity;
        this.features = new HashSet<>(features);
    }

    public boolean hasAllOf(Set<RoomFeature> required) {
        return features.containsAll(required);
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public UUID getBuildingId() {
        return buildingId;
    }

    public int getCapacity() {
        return capacity;
    }

    public Set<RoomFeature> getFeatures() {
        return Set.copyOf(features);
    }
}
