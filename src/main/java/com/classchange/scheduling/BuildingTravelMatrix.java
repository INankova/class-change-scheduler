package com.classchange.scheduling;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class BuildingTravelMatrix {

    private final Map<UUID, Map<UUID, Integer>> minutes;
    private final int unknownRouteMinutes;

    private BuildingTravelMatrix(Map<UUID, Map<UUID, Integer>> minutes, int unknownRouteMinutes) {
        this.minutes = minutes;
        this.unknownRouteMinutes = unknownRouteMinutes;
    }

    public static BuildingTravelMatrix of(Collection<BuildingTravel> routes, int unknownRouteMinutes) {
        if (unknownRouteMinutes <= 0) {
            throw new IllegalArgumentException("an unknown route must cost something, not " + unknownRouteMinutes);
        }
        Map<UUID, Map<UUID, Integer>> copy = new HashMap<>();
        for (BuildingTravel route : routes) {
            copy.computeIfAbsent(route.getFromBuildingId(), k -> new HashMap<>())
                    .put(route.getToBuildingId(), route.getMinutes());
        }
        copy.replaceAll((from, to) -> Map.copyOf(to));
        return new BuildingTravelMatrix(Map.copyOf(copy), unknownRouteMinutes);
    }

    public int minutesBetween(UUID from, UUID to) {
        Integer known = minutes.getOrDefault(from, Map.of()).get(to);
        if (known != null) {
            return known;
        }
        return from.equals(to) ? 0 : unknownRouteMinutes;
    }

    public int getUnknownRouteMinutes() {
        return unknownRouteMinutes;
    }
}
