package com.classchange.identity;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StudentRepository extends JpaRepository<Student, UUID> {

    java.util.Optional<Student> findByEmail(String email);

    @Query("""
            SELECT DISTINCT m.student
            FROM GroupMembership m
            WHERE m.group.id IN :groupIds
              AND m.validFrom <= :on
              AND (m.validTo IS NULL OR m.validTo >= :on)
            """)
    List<Student> findMembersOfGroupsOn(@Param("groupIds") Collection<UUID> groupIds, @Param("on") LocalDate on);
}
