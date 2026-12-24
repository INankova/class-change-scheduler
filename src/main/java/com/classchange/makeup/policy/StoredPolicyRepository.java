package com.classchange.makeup.policy;

import java.util.Optional;
import java.util.UUID;

import com.classchange.makeup.Preset;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoredPolicyRepository extends JpaRepository<StoredPolicy, UUID> {

    Optional<StoredPolicy> findFirstByPresetOrderByVersionDesc(Preset preset);
}
