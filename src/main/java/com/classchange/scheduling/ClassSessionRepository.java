package com.classchange.scheduling;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ClassSessionRepository extends JpaRepository<ClassSession, UUID> {

    List<ClassSession> findBySeriesIdOrderByStartsAt(UUID seriesId);
}
