package com.classchange.makeup;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToDoubleFunction;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.GroupSession;
import com.classchange.availability.Leaning;
import com.classchange.availability.Preference;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;

public final class SubScores {

    private static final double EVERYBODY_CAN_COME = 1.0;
    private static final int MINUTES_PER_SLOT = 15;
    private static final double HALF_LIFE_IN_DAYS = 7.0;
    private static final double BEFORE_THE_ORIGINAL = 0.9;
    private static final int SAME_TRIP_MINUTES = 15;
    private static final int SHORT_WAIT_MINUTES = 60;
    private static final double SAME_TRIP = 1.0;
    private static final double SHORT_WAIT = 0.8;
    private static final double SAME_DAY = 0.5;
    private static final double A_TRIP_OF_ITS_OWN = 0.15;
    private static final double NOBODY_TO_INCONVENIENCE = 1.0;
    private static final int MINUTES_PER_HOUR = 60;
    private static final LocalTime CORE_FROM = LocalTime.of(9, 0);
    private static final LocalTime CORE_TO = LocalTime.of(16, 0);
    private static final LocalTime SHOULDER_FROM = LocalTime.of(8, 0);
    private static final LocalTime EVENING_FROM = LocalTime.of(18, 0);
    private static final LocalTime EVENING_TO = LocalTime.of(20, 0);
    private static final double CORE_HOURS = 1.0;
    private static final double SHOULDER_HOURS = 0.8;
    private static final double EVENING_HOURS = 0.4;
    private static final double OUT_OF_HOURS = 0.1;
    private static final double OUTSIDE_THE_USUAL_BAND = 0.8;
    private static final double COMFORTABLY_FULL = 0.6;
    private static final double SPARSELY_FULL = 0.3;
    private static final double SPARSE_FIT = 0.3;
    private static final double CAVERNOUS_FIT = 0.1;
    private static final double THE_ROOM_IT_HAD = 0.15;
    private static final double THE_BUILDING_THEY_ARE_IN = 0.1;
    private static final double A_RUSHED_CHANGE = 0.4;
    private static final double AN_HOUR_THEY_PREFER = 1.0;
    private static final double AN_HOUR_UNSPOKEN_FOR = 0.6;
    private static final double AN_HOUR_THEY_AVOID = 0.2;
    private static final double ALREADY_ON_CAMPUS = 0.2;

    private SubScores() {
    }

    public static double of(Criterion criterion, AvailabilitySnapshot snapshot,
                            Candidate candidate, SuggestionPolicy policy) {
        return switch (criterion) {
            case ATTENDANCE -> attendance(snapshot, candidate);
            case RECENCY -> recency(candidate.date(), snapshot.originalDate());
            case ADJACENCY -> adjacency(snapshot, candidate);
            case TIME_OF_DAY -> timeOfDay(snapshot, candidate);
            case ROOM_FIT -> roomFit(snapshot, candidate);
            case INSTRUCTOR_PREFERENCE -> instructorPreference(snapshot, candidate);
            case LOAD_BALANCE -> loadBalance(snapshot, candidate, policy.comfortableHoursADay());
            case TRAVEL -> travel(snapshot, candidate);
        };
    }

    public static double recency(LocalDate candidate, LocalDate original) {
        long days = Math.abs(ChronoUnit.DAYS.between(original, candidate));
        double score = Math.pow(0.5, days / HALF_LIFE_IN_DAYS);
        return candidate.isBefore(original) ? score * BEFORE_THE_ORIGINAL : score;
    }

    public static double attendance(AvailabilitySnapshot snapshot, Candidate... sittings) {
        int headcount = snapshot.distinctHeadcount();
        if (headcount == 0) {
            return EVERYBODY_CAN_COME;
        }
        return whoCanCome(snapshot, sittings) / (double) headcount;
    }

    public static int whoCanCome(AvailabilitySnapshot snapshot, Candidate... sittings) {
        return snapshot.distinctHeadcount() - keptAwayBy(snapshot, sittings).size();
    }

    public static Map<UUID, Set<UUID>> keptAwayBy(AvailabilitySnapshot snapshot,
                                                  Candidate... sittings) {
        Map<UUID, Set<UUID>> keptAway = new LinkedHashMap<>();
        snapshot.studentMemberships().forEach((student, elsewhere) -> {
            Set<UUID> clashing = whichOfThemClash(snapshot, elsewhere, sittings);
            if (!clashing.isEmpty()) {
                keptAway.put(student, clashing);
            }
        });
        return keptAway;
    }

    private static Set<UUID> whichOfThemClash(AvailabilitySnapshot snapshot, Set<UUID> groups,
                                              Candidate... sittings) {
        Set<UUID> clashing = new LinkedHashSet<>();
        for (Candidate sitting : sittings) {
            int day = snapshot.days().indexOf(sitting.date());
            long during = SlotGrid.run(sitting.startSlot(),
                    SlotGrid.slotsFor(snapshot.sessionDuration()));
            for (UUID group : groups) {
                if ((snapshot.otherGroupBusy().get(group)[day] & during) != 0L) {
                    clashing.add(group);
                }
            }
        }
        return clashing;
    }

    public static double instructorPreference(AvailabilitySnapshot snapshot, Candidate candidate) {
        int day = snapshot.days().indexOf(candidate.date());
        int starts = candidate.startSlot();
        int ends = starts + SlotGrid.slotsFor(snapshot.sessionDuration());
        double leaning = AN_HOUR_UNSPOKEN_FOR;
        for (Preference window : snapshot.instructorPreferences()) {
            if (window.day() != day) {
                continue;
            }
            if (window.leaning() == Leaning.AVOID && overlaps(window, starts, ends)) {
                leaning = AN_HOUR_THEY_AVOID;
                break;
            }
            if (window.leaning() == Leaning.PREFERRED && holds(window, starts, ends)) {
                leaning = AN_HOUR_THEY_PREFER;
            }
        }
        long busy = snapshot.calendarOpen()[day] & ~snapshot.instructorFree()[day];
        if (busy != 0L) {
            leaning += ALREADY_ON_CAMPUS;
        }
        return Math.min(1.0, leaning);
    }

    private static boolean overlaps(Preference window, int starts, int ends) {
        return window.fromSlot() < ends && starts < window.toSlot();
    }

    private static boolean holds(Preference window, int starts, int ends) {
        return window.fromSlot() <= starts && ends <= window.toSlot();
    }

    public static double roomFit(AvailabilitySnapshot snapshot, Candidate candidate) {
        RoomSlots room = roomOf(snapshot, candidate.roomId());
        double fit = fillGrade(snapshot.distinctHeadcount() / (double) room.capacity());
        if (room.roomId().equals(snapshot.originalRoomId())) {
            fit += THE_ROOM_IT_HAD;
        }
        if (room.buildingId().equals(buildingNextDoor(snapshot, candidate))) {
            fit += THE_BUILDING_THEY_ARE_IN;
        }
        return Math.min(1.0, fit);
    }

    private static double fillGrade(double filled) {
        if (filled >= COMFORTABLY_FULL) {
            return 1.0;
        }
        if (filled >= SPARSELY_FULL) {
            return SPARSE_FIT + (filled - SPARSELY_FULL) * (1.0 - SPARSE_FIT)
                    / (COMFORTABLY_FULL - SPARSELY_FULL);
        }
        return CAVERNOUS_FIT;
    }

    private static UUID buildingNextDoor(AvailabilitySnapshot snapshot, Candidate candidate) {
        int day = snapshot.days().indexOf(candidate.date());
        int ends = candidate.startSlot() + SlotGrid.slotsFor(snapshot.sessionDuration());
        UUID building = null;
        int nearest = Integer.MAX_VALUE;
        for (List<GroupSession> held : snapshot.groupSessions().values()) {
            for (GroupSession meeting : held) {
                if (meeting.day() != day) {
                    continue;
                }
                int gap = slotsBetween(meeting, candidate.startSlot(), ends);
                if (gap < nearest) {
                    nearest = gap;
                    building = meeting.buildingId();
                }
            }
        }
        return building;
    }

    private static int slotsBetween(GroupSession meeting, int starts, int ends) {
        if (meeting.toSlot() <= starts) {
            return starts - meeting.toSlot();
        }
        if (meeting.fromSlot() >= ends) {
            return meeting.fromSlot() - ends;
        }
        return 0;
    }

    public static double travel(AvailabilitySnapshot snapshot, Candidate candidate) {
        RoomSlots room = roomOf(snapshot, candidate.roomId());
        int day = snapshot.days().indexOf(candidate.date());
        int ends = candidate.startSlot() + SlotGrid.slotsFor(snapshot.sessionDuration());
        return headcountWeighted(snapshot, group -> {
            double score = 1.0;
            GroupSession before = null;
            GroupSession after = null;
            for (GroupSession meeting : snapshot.groupSessions()
                    .getOrDefault(group, List.of())) {
                if (meeting.day() != day) {
                    continue;
                }
                if (meeting.toSlot() <= candidate.startSlot()
                        && (before == null || meeting.toSlot() > before.toSlot())) {
                    before = meeting;
                }
                if (meeting.fromSlot() >= ends
                        && (after == null || meeting.fromSlot() < after.fromSlot())) {
                    after = meeting;
                }
            }
            if (tooTightToWalk(snapshot, before, candidate.startSlot() - toSlotOf(before), room)) {
                score -= A_RUSHED_CHANGE;
            }
            if (tooTightToWalk(snapshot, after, fromSlotOf(after) - ends, room)) {
                score -= A_RUSHED_CHANGE;
            }
            return clampedToUnit(score);
        });
    }

    private static boolean tooTightToWalk(AvailabilitySnapshot snapshot, GroupSession meeting,
                                          int gapInSlots, RoomSlots room) {
        return meeting != null && gapInSlots * MINUTES_PER_SLOT
                < snapshot.travelTimes().between(meeting.buildingId(), room.buildingId());
    }

    private static int toSlotOf(GroupSession meeting) {
        return meeting == null ? 0 : meeting.toSlot();
    }

    private static int fromSlotOf(GroupSession meeting) {
        return meeting == null ? 0 : meeting.fromSlot();
    }

    private static RoomSlots roomOf(AvailabilitySnapshot snapshot, UUID roomId) {
        for (RoomSlots room : snapshot.eligibleRooms()) {
            if (room.roomId().equals(roomId)) {
                return room;
            }
        }
        throw new IllegalArgumentException("room " + roomId + " is not one the snapshot offers");
    }

    public static double timeOfDay(AvailabilitySnapshot snapshot, Candidate candidate) {
        double byTheClock = gradeOfHour(SlotGrid.timeOf(candidate.startSlot()));
        return insideTheUsualBand(snapshot, candidate.startSlot())
                ? byTheClock
                : byTheClock * OUTSIDE_THE_USUAL_BAND;
    }

    private static double gradeOfHour(LocalTime start) {
        if (!start.isBefore(CORE_FROM) && start.isBefore(CORE_TO)) {
            return CORE_HOURS;
        }
        if (!start.isBefore(SHOULDER_FROM) && start.isBefore(EVENING_FROM)) {
            return SHOULDER_HOURS;
        }
        if (!start.isBefore(EVENING_FROM) && start.isBefore(EVENING_TO)) {
            return EVENING_HOURS;
        }
        return OUT_OF_HOURS;
    }

    private static boolean insideTheUsualBand(AvailabilitySnapshot snapshot, int start) {
        int earliest = SlotGrid.SLOTS_PER_DAY;
        int latest = -1;
        for (long[] free : snapshot.groupFree().values()) {
            for (int day = 0; day < snapshot.days().size(); day++) {
                long busy = snapshot.calendarOpen()[day] & ~free[day];
                if (busy == 0L) {
                    continue;
                }
                earliest = Math.min(earliest, Long.numberOfTrailingZeros(busy));
                latest = Math.max(latest, Long.SIZE - 1 - Long.numberOfLeadingZeros(busy));
            }
        }
        return latest < 0 || (start >= earliest && start <= latest);
    }

    public static double loadBalance(AvailabilitySnapshot snapshot, Candidate candidate,
                                     double comfortableHoursADay) {
        int day = snapshot.days().indexOf(candidate.date());
        double adding = snapshot.sessionDuration().toMinutes() / (double) MINUTES_PER_HOUR;
        return headcountWeighted(snapshot, group -> {
            long busy = snapshot.calendarOpen()[day] & ~snapshot.groupFree().get(group)[day];
            double taken = Long.bitCount(busy) * (double) MINUTES_PER_SLOT / MINUTES_PER_HOUR;
            return clampedToUnit(1.0 - (taken + adding) / comfortableHoursADay);
        });
    }

    private static double clampedToUnit(double score) {
        return Math.max(0.0, Math.min(1.0, score));
    }

    public static double adjacency(AvailabilitySnapshot snapshot, Candidate candidate) {
        int day = snapshot.days().indexOf(candidate.date());
        int slots = SlotGrid.slotsFor(snapshot.sessionDuration());
        return headcountWeighted(snapshot, group -> closenessTo(snapshot.calendarOpen()[day]
                & ~snapshot.groupFree().get(group)[day], candidate.startSlot(), slots));
    }

    private static double headcountWeighted(AvailabilitySnapshot snapshot,
                                            ToDoubleFunction<UUID> perGroup) {
        double byHeadcount = 0.0;
        double people = 0.0;
        double byGroup = 0.0;
        int groups = 0;

        for (Map.Entry<UUID, long[]> group : snapshot.groupFree().entrySet()) {
            double score = perGroup.applyAsDouble(group.getKey());
            int size = snapshot.groupSizes().getOrDefault(group.getKey(), 0);
            byHeadcount += score * size;
            people += size;
            byGroup += score;
            groups++;
        }

        if (groups == 0) {
            return NOBODY_TO_INCONVENIENCE;
        }
        return people > 0 ? byHeadcount / people : byGroup / groups;
    }

    private static double closenessTo(long busy, int start, int slots) {
        if (busy == 0L) {
            return A_TRIP_OF_ITS_OWN;
        }
        int nearest = Integer.MAX_VALUE;
        for (int slot = 0; slot < SlotGrid.SLOTS_PER_DAY; slot++) {
            if ((busy & (1L << slot)) == 0L) {
                continue;
            }
            int gap = slot < start ? start - slot - 1 : slot - (start + slots);
            nearest = Math.min(nearest, Math.max(0, gap));
        }
        return gradeOf(nearest * MINUTES_PER_SLOT);
    }

    private static double gradeOf(int minutes) {
        if (minutes <= SAME_TRIP_MINUTES) {
            return SAME_TRIP;
        }
        if (minutes <= SHORT_WAIT_MINUTES) {
            return SHORT_WAIT;
        }
        return SAME_DAY;
    }
}
