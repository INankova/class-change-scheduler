package com.classchange.makeup;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;

public final class SlotFinder {

    private SlotFinder() {
    }

    public static List<Candidate> find(AvailabilitySnapshot snapshot, Instant notBefore) {
        return find(snapshot, notBefore, Set.of());
    }

    public static List<Candidate> find(AvailabilitySnapshot snapshot, Instant notBefore,
                                       Set<Blocker> ignored) {
        int slots = SlotGrid.slotsFor(snapshot.sessionDuration());
        List<Candidate> candidates = new ArrayList<>();

        for (int day = 0; day < snapshot.days().size(); day++) {
            if (!ignored.contains(Blocker.DAY_FULL)
                    && !snapshot.dailyLoad().roomFor(day, slots)) {
                continue;
            }
            long runs = SlotGrid.runsOfLength(freeOn(snapshot, day, ignored), slots);
            if (!ignored.contains(Blocker.PERIOD_BOUNDARY)) {
                runs &= snapshot.periodStarts()[day];
            }
            if (!ignored.contains(Blocker.NOTICE)) {
                runs &= fromTheDeadline(snapshot, snapshot.days().get(day), notBefore, slots);
            }
            placeInRooms(snapshot, day, runs, slots, ignored, candidates);
        }
        return List.copyOf(candidates);
    }

    private static long freeOn(AvailabilitySnapshot snapshot, int day, Set<Blocker> ignored) {
        long free = snapshot.calendarOpen()[day];
        if (!ignored.contains(Blocker.INSTRUCTOR)) {
            free &= snapshot.instructorFree()[day];
        }
        if (!ignored.contains(Blocker.GROUPS)) {
            for (long[] group : snapshot.groupFree().values()) {
                free &= group[day];
            }
        }
        return free;
    }

    private static void placeInRooms(AvailabilitySnapshot snapshot, int day, long runs, int slots,
                                     Set<Blocker> ignored, List<Candidate> candidates) {
        List<RoomSlots> rooms = snapshot.eligibleRooms();
        long[] roomRuns = new long[rooms.size()];
        long anyRoom = 0L;
        for (int room = 0; room < rooms.size(); room++) {
            roomRuns[room] = SlotGrid.runsOfLength(rooms.get(room).free()[day], slots);
            anyRoom |= roomRuns[room];
        }
        if (ignored.contains(Blocker.ROOM)) {
            anyRoom = SlotGrid.wholeDay();
        }
        for (long bits = runs & anyRoom; bits != 0; bits &= bits - 1) {
            int startSlot = Long.numberOfTrailingZeros(bits);
            candidates.add(new Candidate(snapshot.days().get(day), startSlot,
                    tightestFreeRoom(rooms, roomRuns, startSlot)));
        }
    }

    private static UUID tightestFreeRoom(List<RoomSlots> rooms, long[] roomRuns, int startSlot) {
        RoomSlots tightest = null;
        for (int room = 0; room < rooms.size(); room++) {
            if ((roomRuns[room] & (1L << startSlot)) == 0) {
                continue;
            }
            if (tightest == null || rooms.get(room).capacity() < tightest.capacity()) {
                tightest = rooms.get(room);
            }
        }
        return tightest == null ? null : tightest.roomId();
    }

    private static long fromTheDeadline(AvailabilitySnapshot snapshot, LocalDate day,
                                        Instant notBefore, int slots) {
        long allowed = 0L;
        for (int slot = 0; slot + slots <= SlotGrid.SLOTS_PER_DAY; slot++) {
            Instant starts = ZonedDateTime
                    .of(day, SlotGrid.timeOf(slot), snapshot.campusZone()).toInstant();
            if (!starts.isBefore(notBefore)) {
                allowed |= 1L << slot;
            }
        }
        return allowed;
    }

}
