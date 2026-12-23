package com.classchange.scheduling;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class BuildingTravelService {

    private final BuildingTravelRepository routes;
    private final int unknownRouteMinutes;

    BuildingTravelService(BuildingTravelRepository routes,
                          @Value("${classchange.rooms.unknown-route-minutes}") int unknownRouteMinutes) {
        this.routes = routes;
        this.unknownRouteMinutes = unknownRouteMinutes;
    }

    public BuildingTravelMatrix load() {
        return BuildingTravelMatrix.of(routes.findAll(), unknownRouteMinutes);
    }
}
