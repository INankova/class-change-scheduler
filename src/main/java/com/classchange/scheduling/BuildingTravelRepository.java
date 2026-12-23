package com.classchange.scheduling;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BuildingTravelRepository extends JpaRepository<BuildingTravel, UUID> {

    java.util.Optional<BuildingTravel> findByFromBuildingIdAndToBuildingId(UUID fromBuildingId, UUID toBuildingId);
}
