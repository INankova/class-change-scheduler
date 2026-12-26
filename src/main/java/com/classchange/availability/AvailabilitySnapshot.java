package com.classchange.availability;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public record AvailabilitySnapshot(ZoneId campusZone, List<LocalDate> days,
                                   Duration sessionDuration, int distinctHeadcount,
                                   Set<Feature> requiredFeatures, UUID originalRoomId,
                                   LocalDate originalDate, LocalTime originalStartTime,
                                   long[] instructorFree, long[] calendarOpen, long[] periodStarts,
                                   Map<UUID, long[]> groupFree, Map<UUID, Integer> groupSizes,
                                   Map<UUID, Set<UUID>> studentMemberships,
                                   Map<UUID, long[]> otherGroupBusy,
                                   Map<UUID, List<GroupSession>> groupSessions,
                                   TravelTimes travelTimes,
                                   List<Preference> instructorPreferences,
                                   List<RoomSlots> eligibleRooms, DailyLoad dailyLoad) {

    public AvailabilitySnapshot(ZoneId campusZone, List<LocalDate> days,
                                Duration sessionDuration, int distinctHeadcount,
                                Set<Feature> requiredFeatures, UUID originalRoomId,
                                LocalDate originalDate, LocalTime originalStartTime,
                                long[] instructorFree, long[] calendarOpen, long[] periodStarts,
                                Map<UUID, long[]> groupFree, Map<UUID, Integer> groupSizes,
                                Map<UUID, Set<UUID>> studentMemberships,
                                Map<UUID, long[]> otherGroupBusy,
                                Map<UUID, List<GroupSession>> groupSessions,
                                TravelTimes travelTimes,
                                List<Preference> instructorPreferences,
                                List<RoomSlots> eligibleRooms) {
        this(campusZone, days, sessionDuration, distinctHeadcount, requiredFeatures,
                originalRoomId, originalDate, originalStartTime, instructorFree, calendarOpen,
                periodStarts, groupFree, groupSizes, studentMemberships, otherGroupBusy,
                groupSessions, travelTimes, instructorPreferences, eligibleRooms,
                DailyLoad.noCeiling());
    }

    public AvailabilitySnapshot {
        days = List.copyOf(days);
        requiredFeatures = Set.copyOf(requiredFeatures);
        instructorFree = instructorFree.clone();
        calendarOpen = calendarOpen.clone();
        periodStarts = periodStarts.clone();
        groupFree = Map.copyOf(groupFree);
        groupSizes = Map.copyOf(groupSizes);
        Map<UUID, Set<UUID>> everyoneElse = new LinkedHashMap<>();
        studentMemberships.forEach((student, groups) ->
                everyoneElse.put(student, Set.copyOf(groups)));
        studentMemberships = Map.copyOf(everyoneElse);
        otherGroupBusy = Map.copyOf(otherGroupBusy);
        Map<UUID, List<GroupSession>> held = new LinkedHashMap<>();
        groupSessions.forEach((group, sessions) -> held.put(group, List.copyOf(sessions)));
        groupSessions = Map.copyOf(held);
        instructorPreferences = List.copyOf(instructorPreferences);
        eligibleRooms = List.copyOf(eligibleRooms);
    }
}
