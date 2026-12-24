package com.classchange.scheduling;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UnavailabilityRepository extends JpaRepository<Unavailability, UUID> {
}
