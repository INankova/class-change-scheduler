package com.classchange.makeup;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToDoubleFunction;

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
    private static final double COMFORTABLE_HOURS_A_DAY = 6.0;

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

    public static double loadBalance(AvailabilitySnapshot snapshot, Candidate candidate) {
        int day = snapshot.days().indexOf(candidate.date());
        double adding = snapshot.sessionDuration().toMinutes() / (double) MINUTES_PER_HOUR;
        return headcountWeighted(snapshot, free -> {
            long busy = snapshot.calendarOpen()[day] & ~free[day];
            double taken = Long.bitCount(busy) * (double) MINUTES_PER_SLOT / MINUTES_PER_HOUR;
            return clampedToUnit(1.0 - (taken + adding) / COMFORTABLE_HOURS_A_DAY);
        });
    }

    private static double clampedToUnit(double score) {
        return Math.max(0.0, Math.min(1.0, score));
    }

    public static double adjacency(AvailabilitySnapshot snapshot, Candidate candidate) {
        int day = snapshot.days().indexOf(candidate.date());
        int slots = SlotGrid.slotsFor(snapshot.sessionDuration());
        return headcountWeighted(snapshot, free -> closenessTo(
                snapshot.calendarOpen()[day] & ~free[day], candidate.startSlot(), slots));
    }

    private static double headcountWeighted(AvailabilitySnapshot snapshot,
                                            ToDoubleFunction<long[]> perGroup) {
        double byHeadcount = 0.0;
        double people = 0.0;
        double byGroup = 0.0;
        int groups = 0;

        for (Map.Entry<UUID, long[]> group : snapshot.groupFree().entrySet()) {
            double score = perGroup.applyAsDouble(group.getValue());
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
