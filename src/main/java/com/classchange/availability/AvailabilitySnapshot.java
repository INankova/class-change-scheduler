package com.classchange.availability;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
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
                                   List<RoomSlots> eligibleRooms) {

    public AvailabilitySnapshot {
        days = List.copyOf(days);
        requiredFeatures = Set.copyOf(requiredFeatures);
        instructorFree = instructorFree.clone();
        calendarOpen = calendarOpen.clone();
        periodStarts = periodStarts.clone();
        groupFree = Map.copyOf(groupFree);
        groupSizes = Map.copyOf(groupSizes);
        eligibleRooms = List.copyOf(eligibleRooms);
    }
}
