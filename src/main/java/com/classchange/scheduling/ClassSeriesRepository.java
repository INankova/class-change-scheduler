package com.classchange.scheduling;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ClassSeriesRepository extends JpaRepository<ClassSeries, UUID> {

    java.util.Optional<ClassSeries> findByTermIdAndCourseIdAndDayOfWeekAndLocalStartTime(
            UUID termId, UUID courseId, java.time.DayOfWeek dayOfWeek, java.time.LocalTime localStartTime);
}
