package com.classchange.scheduling;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AcademicCalendarRepository extends JpaRepository<AcademicCalendar, UUID> {

    boolean existsByTermId(UUID termId);
}
