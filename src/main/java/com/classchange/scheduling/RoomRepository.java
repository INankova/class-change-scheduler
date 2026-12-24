package com.classchange.scheduling;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomRepository extends JpaRepository<Room, UUID> {

    Optional<Room> findByBuildingIdAndCode(UUID buildingId, String code);

    @Query("SELECT r.id FROM Room r WHERE r.capacity >= :minCapacity")
    List<UUID> idsByCapacity(@Param("minCapacity") int minCapacity);

    @Query("""
            SELECT r.id FROM Room r JOIN r.features f
            WHERE r.capacity >= :minCapacity AND f IN :required
            GROUP BY r.id
            HAVING COUNT(DISTINCT f) = :requiredCount
            """)
    List<UUID> idsWithAllFeatures(@Param("minCapacity") int minCapacity,
                                  @Param("required") Collection<RoomFeature> required,
                                  @Param("requiredCount") long requiredCount);

    @Query("""
            SELECT DISTINCT r FROM Room r LEFT JOIN FETCH r.features
            WHERE r.id IN :ids
            ORDER BY r.capacity ASC
            """)
    List<Room> findAllWithFeatures(@Param("ids") Collection<UUID> ids);

    default List<Room> findEligible(int minCapacity, Set<RoomFeature> required) {
        List<UUID> eligible = required.isEmpty()
                ? idsByCapacity(minCapacity)
                : idsWithAllFeatures(minCapacity, required, required.size());
        return eligible.isEmpty() ? List.of() : findAllWithFeatures(eligible);
    }
}
