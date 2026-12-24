package com.classchange.availability;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.LocalTime;

public final class SlotGrid {

    public static final int SLOTS_PER_DAY = 60;

    private static final LocalTime DAY_STARTS_AT = LocalTime.of(7, 0);
    private static final int SLOT_MINUTES = 15;
    private static final long WITHIN_THE_DAY = (1L << SLOTS_PER_DAY) - 1;

    static {
        if (SLOTS_PER_DAY > Long.SIZE - 1) {
            throw new IllegalStateException("a day wider than 63 slots needs more than one word");
        }
    }

    private SlotGrid() {
    }

    public static int slotOf(LocalTime time) {
        int minutes = (int) Duration.between(DAY_STARTS_AT, time).toMinutes();
        if (minutes < 0 || minutes % SLOT_MINUTES != 0) {
            throw new IllegalArgumentException(time + " is not the start of a slot");
        }
        int slot = minutes / SLOT_MINUTES;
        if (slot >= SLOTS_PER_DAY) {
            throw new IllegalArgumentException(time + " is past the end of the gridded day");
        }
        return slot;
    }

    public static LocalTime timeOf(int slot) {
        if (slot < 0 || slot >= SLOTS_PER_DAY) {
            throw new IllegalArgumentException(slot + " is not a slot of the day");
        }
        return DAY_STARTS_AT.plusMinutes((long) slot * SLOT_MINUTES);
    }

    public static int slotsFor(Duration length) {
        if (length.isZero() || length.isNegative()) {
            throw new IllegalArgumentException("a session of " + length + " occupies nothing");
        }
        return (int) ((length.toMinutes() + SLOT_MINUTES - 1) / SLOT_MINUTES);
    }

    public static long runsOfLength(long free, int slots) {
        if (slots < 1) {
            throw new IllegalArgumentException(slots + " slots is not a session");
        }
        if (slots > SLOTS_PER_DAY) {
            return 0L;
        }
        long runs = free;
        for (int shifted = 1; shifted < slots; shifted++) {
            runs &= free >>> shifted;
        }
        return runs & (WITHIN_THE_DAY >>> (slots - 1));
    }

    public static long between(LocalTime from, LocalTime to) {
        int first = Math.max(0, slotIndexAt(from));
        int afterLast = Math.min(SLOTS_PER_DAY, slotIndexAt(to));
        if (afterLast <= first) {
            return 0L;
        }
        return (WITHIN_THE_DAY >>> (SLOTS_PER_DAY - (afterLast - first))) << first;
    }

    public static long coveredOn(LocalDate day, ZoneId zone, Instant from, Instant to) {
        ZonedDateTime opens = ZonedDateTime.of(day, DAY_STARTS_AT, zone);
        ZonedDateTime closes = opens.plusMinutes((long) SLOTS_PER_DAY * SLOT_MINUTES);
        Instant dayFrom = opens.toInstant();
        Instant dayTo = closes.toInstant();

        Instant start = from.isBefore(dayFrom) ? dayFrom : from;
        Instant end = to.isAfter(dayTo) ? dayTo : to;
        if (!start.isBefore(end)) {
            return 0L;
        }
        long slotSeconds = SLOT_MINUTES * 60L;
        int first = (int) (Duration.between(dayFrom, start).toSeconds() / slotSeconds);
        int afterLast = (int) ((Duration.between(dayFrom, end).toSeconds() + slotSeconds - 1)
                / slotSeconds);
        return (WITHIN_THE_DAY >>> (SLOTS_PER_DAY - (afterLast - first))) << first;
    }

    private static int slotIndexAt(LocalTime time) {
        int minutes = (int) Duration.between(DAY_STARTS_AT, time).toMinutes();
        if (minutes % SLOT_MINUTES != 0) {
            throw new IllegalArgumentException(time + " is not on the grid");
        }
        return minutes / SLOT_MINUTES;
    }

    public static long run(int start, int slots) {
        if (slots < 1) {
            throw new IllegalArgumentException("a run of " + slots + " slots is not a run");
        }
        if (start < 0 || start + slots > SLOTS_PER_DAY) {
            throw new IllegalArgumentException(
                    "a run of " + slots + " slots from " + start + " leaves the teaching day");
        }
        return (WITHIN_THE_DAY >>> (SLOTS_PER_DAY - slots)) << start;
    }

    public static long wholeDay() {
        return WITHIN_THE_DAY;
    }

    public static long everyHalfHour() {
        long boundaries = 0L;
        for (int slot = 0; slot < SLOTS_PER_DAY; slot += 30 / SLOT_MINUTES) {
            boundaries |= 1L << slot;
        }
        return boundaries;
    }
}
