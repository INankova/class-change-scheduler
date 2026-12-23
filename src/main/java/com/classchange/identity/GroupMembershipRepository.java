package com.classchange.identity;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupMembershipRepository extends JpaRepository<GroupMembership, UUID> {

    boolean existsByStudent_IdAndGroup_Id(UUID studentId, UUID groupId);
}
