package com.classchange.identity;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupMembershipRepository extends JpaRepository<GroupMembership, UUID> {

    boolean existsByStudent_IdAndGroup_Id(UUID studentId, UUID groupId);

    @Query("""
            SELECT DISTINCT new com.classchange.identity.GroupMember(
                m.group.id, m.group.code, m.student.id, m.student.email)
            FROM GroupMembership m
            WHERE m.group.id IN :groupIds
              AND m.validFrom <= :on
              AND (m.validTo IS NULL OR m.validTo >= :on)
            ORDER BY m.group.code, m.student.email
            """)
    List<GroupMember> findMembersOfGroupsOn(@Param("groupIds") Collection<UUID> groupIds,
                                           @Param("on") LocalDate on);

    @Query("""
            SELECT DISTINCT new com.classchange.identity.SecondaryMembership(
                m.student.id, m.group.id)
            FROM GroupMembership m
            WHERE m.student.id IN :studentIds
              AND m.group.id NOT IN :exceptGroups
              AND m.validFrom <= :to
              AND (m.validTo IS NULL OR m.validTo >= :from)
            """)
    List<SecondaryMembership> findOtherGroupsOf(@Param("studentIds") Collection<UUID> studentIds,
                                                @Param("exceptGroups") Collection<UUID> exceptGroups,
                                                @Param("from") LocalDate from,
                                                @Param("to") LocalDate to);

    @Query("""
            SELECT DISTINCT m.group.id
            FROM GroupMembership m
            WHERE m.student.id = :studentId
              AND m.validFrom <= :to
              AND (m.validTo IS NULL OR m.validTo >= :from)
            """)
    List<UUID> findGroupIdsOf(@Param("studentId") UUID studentId,
                              @Param("from") LocalDate from, @Param("to") LocalDate to);
}
