package com.classchange.availability;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public record TravelTimes(Map<UUID, Map<UUID, Integer>> minutes, int unknownRouteMinutes) {

    public TravelTimes {
        Map<UUID, Map<UUID, Integer>> copied = new LinkedHashMap<>();
        minutes.forEach((from, to) -> copied.put(from, Map.copyOf(to)));
        minutes = Map.copyOf(copied);
    }

    public static TravelTimes assuming(int unknownRouteMinutes) {
        return new TravelTimes(Map.of(), unknownRouteMinutes);
    }

    public int between(UUID from, UUID to) {
        Integer known = minutes.getOrDefault(from, Map.of()).get(to);
        if (known != null) {
            return known;
        }
        return from.equals(to) ? 0 : unknownRouteMinutes;
    }
}
