package com.classchange.identity;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentGroupRepository extends JpaRepository<StudentGroup, UUID> {

    Optional<StudentGroup> findByTermIdAndCode(UUID termId, String code);
}
