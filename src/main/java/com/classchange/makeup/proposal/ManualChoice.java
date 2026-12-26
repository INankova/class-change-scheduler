package com.classchange.makeup.proposal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SearchTerms;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.Snapshots;
import com.classchange.makeup.Attendance;
import com.classchange.makeup.Blocker;
import com.classchange.makeup.Candidate;
import com.classchange.makeup.Obstacle;
import com.classchange.makeup.Obstacles;
import com.classchange.makeup.Outcome;
import com.classchange.makeup.Preset;
import com.classchange.makeup.Ranking;
import com.classchange.makeup.Relaxation;
import com.classchange.makeup.Sitting;
import com.classchange.makeup.policy.Policies;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ManualChoice {

    private static final Set<Relaxation> AS_PICKED = Set.of(Relaxation.LATER_TEACHING_HOURS,
            Relaxation.CAPACITY_FOR_THOSE_WHO_CAN_COME);
    private static final int FURTHEST_AHEAD = 30;
    private static final int ONE_DAY = 1;

    private final Snapshots snapshots;
    private final Policies policies;
    private final Proposals proposals;

    ManualChoice(Snapshots snapshots, Policies policies, Proposals proposals) {
        this.snapshots = snapshots;
        this.policies = policies;
        this.proposals = proposals;
    }

    @Transactional(readOnly = true)
    public Verdict weigh(UUID sessionId, LocalDate date, LocalTime startTime, UUID roomId,
                         Instant asked) {
        int slot;
        try {
            slot = SlotGrid.slotOf(startTime);
        } catch (IllegalArgumentException notOnTheGrid) {
            return new Verdict.OutOfReach(date, startTime,
                    "classes start on the quarter hour between 07:00 and 22:00");
        }
        LocalDate opens = LocalDate.ofInstant(asked, snapshots.campusZoneOf(sessionId)).plusDays(1);
        if (date.isBefore(opens) || date.isAfter(opens.plusDays(FURTHEST_AHEAD))) {
            return new Verdict.OutOfReach(date, startTime,
                    "make-up classes are booked between " + opens + " and "
                            + opens.plusDays(FURTHEST_AHEAD));
        }

        AvailabilitySnapshot snapshot = snapshots.forSession(sessionId, theDay(date));
        if (snapshot.days().isEmpty()) {
            return new Verdict.OutOfReach(date, startTime, "the term does not teach that day");
        }
        int slots = SlotGrid.slotsFor(snapshot.sessionDuration());
        if (slot + slots > SlotGrid.SLOTS_PER_DAY) {
            return new Verdict.OutOfReach(date, startTime,
                    "the class would run past the hours this term teaches");
        }
        long during = SlotGrid.run(slot, slots);
        if ((snapshot.calendarOpen()[0] & during) != during) {
            return new Verdict.OutOfReach(date, startTime,
                    "the class would run past the hours this term teaches");
        }

        List<FreeRoom> rooms = freeThen(snapshot, during);
        Candidate chosen = new Candidate(date, slot, roomId != null ? roomId : anyRoom(snapshot));
        return new Verdict.Weighed(date, startTime, snapshot.sessionDuration(),
                snapshot.campusZone(), inTheWayOf(snapshot, chosen, roomId, rooms, asked),
                Attendance.of(snapshot, new Sitting.Once(chosen)), rooms);
    }

    @Transactional
    public Proposed take(UUID announcementId, UUID sessionId, LocalDate date, LocalTime startTime,
                         UUID roomId, Preset preset, Instant asked) {
        Verdict verdict = weigh(sessionId, date, startTime, roomId, asked);
        if (verdict instanceof Verdict.OutOfReach(LocalDate on, LocalTime at, String why)) {
            throw new OutOfReachException(on + " at " + at + ": " + why);
        }
        Verdict.Weighed weighed = (Verdict.Weighed) verdict;
        if (weighed.rooms().stream().noneMatch(room -> room.roomId().equals(roomId)
                && room.free())) {
            throw new RoomNotFreeException(roomId);
        }
        if (!weighed.canBeTaken()) {
            throw new OutOfReachException("you are teaching something else then");
        }

        AvailabilitySnapshot snapshot = snapshots.forSession(sessionId, theDay(date));
        Sitting once = new Sitting.Once(new Candidate(date, SlotGrid.slotOf(startTime), roomId));
        Outcome.Found found = new Outcome.Found(
                Ranking.of(snapshot, List.of(once), policies.current(preset), AS_PICKED),
                AS_PICKED);
        return Proposed.of(found, proposals.recordByHand(announcementId, found, asked));
    }

    private static UUID anyRoom(AvailabilitySnapshot snapshot) {
        return snapshot.eligibleRooms().isEmpty()
                ? snapshot.originalRoomId() : snapshot.eligibleRooms().getFirst().roomId();
    }

    private static SearchTerms theDay(LocalDate date) {
        return new SearchTerms(date, date, ONE_DAY, true, false, true, false);
    }

    private static List<FreeRoom> freeThen(AvailabilitySnapshot snapshot, long during) {
        List<FreeRoom> rooms = new ArrayList<>();
        for (RoomSlots room : snapshot.eligibleRooms()) {
            rooms.add(new FreeRoom(room.roomId(), room.capacity(),
                    (room.free()[0] & during) == during,
                    room.capacity() < snapshot.distinctHeadcount()));
        }
        return List.copyOf(rooms);
    }

    private static List<Obstacle> inTheWayOf(AvailabilitySnapshot snapshot, Candidate chosen,
                                             UUID roomId, List<FreeRoom> rooms, Instant asked) {
        List<Obstacle> inTheWay = new ArrayList<>(
                Obstacles.inTheWayOf(snapshot, chosen, asked));
        if (roomId == null) {
            return List.copyOf(inTheWay);
        }
        inTheWay.removeIf(obstacle -> obstacle.kind() == Blocker.ROOM);
        if (rooms.stream().noneMatch(room -> room.roomId().equals(roomId) && room.free())) {
            inTheWay.add(new Obstacle(Blocker.ROOM, Set.of(roomId)));
        }
        return List.copyOf(inTheWay);
    }
}
