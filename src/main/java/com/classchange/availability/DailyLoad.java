package com.classchange.availability;

public record DailyLoad(int[] taughtSlots, int ceilingSlots) {

    public DailyLoad {
        taughtSlots = taughtSlots.clone();
    }

    public static DailyLoad noCeiling() {
        return new DailyLoad(new int[0], 0);
    }

    public boolean roomFor(int day, int slots) {
        if (ceilingSlots <= 0 || day < 0 || day >= taughtSlots.length) {
            return true;
        }
        return taughtSlots[day] + slots <= ceilingSlots;
    }
}
