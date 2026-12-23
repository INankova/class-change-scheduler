package com.classchange.scheduling;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomRepository extends JpaRepository<Room, UUID> {

    List<Room> findByCapacityGreaterThanEqualOrderByCapacityAsc(int minCapacity);

    java.util.Optional<Room> findByBuildingIdAndCode(UUID buildingId, String code);

    @Query("""
            SELECT r FROM Room r JOIN r.features f
            WHERE r.capacity >= :minCapacity AND f IN :required
            GROUP BY r
            HAVING COUNT(DISTINCT f) = :requiredCount
            ORDER BY r.capacity ASC
            """)
    List<Room> findWithAllFeatures(@Param("minCapacity") int minCapacity,
                                   @Param("required") Collection<RoomFeature> required,
                                   @Param("requiredCount") long requiredCount);

    default List<Room> findEligible(int minCapacity, Set<RoomFeature> required) {
        return required.isEmpty()
                ? findByCapacityGreaterThanEqualOrderByCapacityAsc(minCapacity)
                : findWithAllFeatures(minCapacity, required, required.size());
    }
}
