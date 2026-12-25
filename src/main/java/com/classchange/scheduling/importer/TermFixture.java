package com.classchange.scheduling.importer;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import com.classchange.scheduling.RoomFeature;

record TermFixture(TermSpec term,
                   List<String> buildings,
                   List<TravelSpec> travel,
                   List<RoomSpec> rooms,
                   List<InstructorSpec> instructors,
                   List<GroupSpec> groups,
                   List<SharedSpec> shared,
                   List<CourseSpec> courses,
                   List<SeriesSpec> series,
                   List<ExternalBookingSpec> externalBookings) {

    record TermSpec(String name, String zoneId, LocalDate startDate, LocalDate endDate,
                    List<LocalDate> holidays) {
    }

    record TravelSpec(String from, String to, int minutes) {
    }

    record RoomSpec(String code, String building, int capacity, Set<RoomFeature> features) {
    }

    record InstructorSpec(String email, int maxDailyContactHours) {
    }

    record GroupSpec(String code, int size) {
    }

    record SharedSpec(List<String> groups, int count) {
    }

    record CourseSpec(String code, String title) {
    }

    record SeriesSpec(String course, String instructor, DayOfWeek dayOfWeek, LocalTime startTime,
                      int durationMinutes, String room, List<String> groups,
                      Set<RoomFeature> requiredFeatures, Set<RoomFeature> preferredFeatures) {

        SeriesSpec {
            preferredFeatures = preferredFeatures == null
                    ? Set.of() : Set.copyOf(preferredFeatures);
        }
    }

    record ExternalBookingSpec(String room, LocalDate date, LocalTime startTime, int durationMinutes) {
    }
}
