package com.classchange.scheduling;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ClassSeriesRepository extends JpaRepository<ClassSeries, UUID> {
}
