package com.classchange.makeup;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;

public final class Obstacles {

    private static final int CLOSEST = 3;

    private Obstacles() {
    }

    public static Why limitingFactor(AvailabilitySnapshot snapshot, Instant notBefore) {
        Blocker freesMost = null;
        int most = 0;
        for (Blocker blocker : Blocker.values()) {
            int freed = SlotFinder.find(snapshot, notBefore, Set.of(blocker)).size();
            if (freed > most) {
                most = freed;
                freesMost = blocker;
            }
        }
        if (freesMost != null) {
            return new Why.OneThing(freesMost, most);
        }
        return new Why.SeveralThings(eachBlockingEverything(snapshot, notBefore));
    }

    private static Set<Blocker> eachBlockingEverything(AvailabilitySnapshot snapshot,
                                                       Instant notBefore) {
        Set<Blocker> onItsOwn = new LinkedHashSet<>();
        for (Blocker blocker : Blocker.values()) {
            Set<Blocker> everythingElse = EnumSet.allOf(Blocker.class);
            everythingElse.remove(blocker);
            if (SlotFinder.find(snapshot, notBefore, everythingElse).isEmpty()) {
                onItsOwn.add(blocker);
            }
        }
        return onItsOwn;
    }

    public static List<NearMiss> nearMisses(AvailabilitySnapshot snapshot, Instant notBefore) {
        List<NearMiss> misses = new ArrayList<>();
        Set<Blocker> everythingButTheGrid = EnumSet.allOf(Blocker.class);
        everythingButTheGrid.remove(Blocker.PERIOD_BOUNDARY);
        for (Candidate candidate : SlotFinder.find(snapshot, notBefore,
                everythingButTheGrid)) {
            List<Obstacle> inTheWay = inTheWayOf(snapshot, candidate, notBefore);
            if (!inTheWay.isEmpty()) {
                misses.add(new NearMiss(candidate.date(), candidate.startSlot(), inTheWay));
            }
        }
        misses.sort(Comparator.comparingInt((NearMiss miss) -> miss.blockedBy().size())
                .thenComparing(NearMiss::date)
                .thenComparingInt(NearMiss::startSlot));
        return List.copyOf(misses.subList(0, Math.min(CLOSEST, misses.size())));
    }

    public static List<Obstacle> inTheWayOf(AvailabilitySnapshot snapshot, Candidate candidate,
                                            Instant notBefore) {
        int day = snapshot.days().indexOf(candidate.date());
        long during = SlotGrid.run(candidate.startSlot(),
                SlotGrid.slotsFor(snapshot.sessionDuration()));
        List<Obstacle> inTheWay = new ArrayList<>();

        if ((snapshot.periodStarts()[day] & 1L << candidate.startSlot()) == 0L) {
            inTheWay.add(new Obstacle(Blocker.PERIOD_BOUNDARY, Set.of()));
        }
        if (!isFreeThroughout(snapshot.instructorFree()[day], during)) {
            inTheWay.add(new Obstacle(Blocker.INSTRUCTOR, Set.of()));
        }
        Set<UUID> busyGroups = new LinkedHashSet<>();
        for (Map.Entry<UUID, long[]> group : snapshot.groupFree().entrySet()) {
            if (!isFreeThroughout(group.getValue()[day], during)) {
                busyGroups.add(group.getKey());
            }
        }
        if (!busyGroups.isEmpty()) {
            inTheWay.add(new Obstacle(Blocker.GROUPS, busyGroups));
        }
        Set<UUID> busyRooms = new LinkedHashSet<>();
        boolean oneIsFree = false;
        for (RoomSlots room : snapshot.eligibleRooms()) {
            if (isFreeThroughout(room.free()[day], during)) {
                oneIsFree = true;
            } else {
                busyRooms.add(room.roomId());
            }
        }
        if (!oneIsFree) {
            inTheWay.add(new Obstacle(Blocker.ROOM, busyRooms));
        }
        if (startsTooSoon(snapshot, candidate, notBefore)) {
            inTheWay.add(new Obstacle(Blocker.NOTICE, Set.of()));
        }
        if (!snapshot.dailyLoad().roomFor(day, Long.bitCount(during))) {
            inTheWay.add(new Obstacle(Blocker.DAY_FULL, Set.of()));
        }
        return List.copyOf(inTheWay);
    }

    private static boolean isFreeThroughout(long free, long during) {
        return (free & during) == during;
    }

    private static boolean startsTooSoon(AvailabilitySnapshot snapshot, Candidate candidate,
                                         Instant notBefore) {
        return ZonedDateTime.of(candidate.date(), SlotGrid.timeOf(candidate.startSlot()),
                snapshot.campusZone()).toInstant().isBefore(notBefore);
    }
}
