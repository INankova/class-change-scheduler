package com.classchange.makeup;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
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

    private SubScores() {
    }

    public static double recency(LocalDate candidate, LocalDate original) {
        long days = Math.abs(ChronoUnit.DAYS.between(original, candidate));
        double score = Math.pow(0.5, days / HALF_LIFE_IN_DAYS);
        return candidate.isBefore(original) ? score * BEFORE_THE_ORIGINAL : score;
    }

    public static double attendance(AvailabilitySnapshot snapshot, Candidate candidate) {
        int headcount = snapshot.distinctHeadcount();
        if (headcount == 0) {
            return EVERYBODY_CAN_COME;
        }
        int day = snapshot.days().indexOf(candidate.date());
        long during = SlotGrid.run(candidate.startSlot(),
                SlotGrid.slotsFor(snapshot.sessionDuration()));

        int keptAway = 0;
        for (Set<UUID> elsewhere : snapshot.studentMemberships().values()) {
            if (clashes(snapshot, elsewhere, day, during)) {
                keptAway++;
            }
        }
        return 1.0 - (double) keptAway / headcount;
    }

    private static boolean clashes(AvailabilitySnapshot snapshot, Set<UUID> groups, int day,
                                   long during) {
        for (UUID group : groups) {
            if ((snapshot.otherGroupBusy().get(group)[day] & during) != 0L) {
                return true;
            }
        }
        return false;
    }

    public static double adjacency(AvailabilitySnapshot snapshot, Candidate candidate) {
        int day = snapshot.days().indexOf(candidate.date());
        int slots = SlotGrid.slotsFor(snapshot.sessionDuration());
        double byHeadcount = 0.0;
        double people = 0.0;
        double byGroup = 0.0;
        int groups = 0;

        for (Map.Entry<UUID, long[]> group : snapshot.groupFree().entrySet()) {
            long busy = snapshot.calendarOpen()[day] & ~group.getValue()[day];
            double score = closenessTo(busy, candidate.startSlot(), slots);
            int size = snapshot.groupSizes().getOrDefault(group.getKey(), 0);
            byHeadcount += score * size;
            people += size;
            byGroup += score;
            groups++;
        }

        if (groups == 0) {
            return SAME_TRIP;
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
