package com.classchange.scheduling;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "building_travel")
public class BuildingTravel {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "from_building_id", nullable = false)
    private UUID fromBuildingId;

    @Column(name = "to_building_id", nullable = false)
    private UUID toBuildingId;

    @Column(nullable = false)
    private int minutes;

    protected BuildingTravel() {
    }

    public BuildingTravel(UUID fromBuildingId, UUID toBuildingId, int minutes) {
        if (minutes < 0) {
            throw new IllegalArgumentException("travel time cannot be negative: " + minutes);
        }
        this.fromBuildingId = fromBuildingId;
        this.toBuildingId = toBuildingId;
        this.minutes = minutes;
    }

    public UUID getId() {
        return id;
    }

    public UUID getFromBuildingId() {
        return fromBuildingId;
    }

    public UUID getToBuildingId() {
        return toBuildingId;
    }

    public int getMinutes() {
        return minutes;
    }
}
