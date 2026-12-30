package com.roysitumorang.busify.models;

import java.util.UUID;

/** A stop of a route. The order starts at 1; distance and minutes count from the first stop. */
public record RouteStop(int stopOrder, UUID terminalId, String terminalName, String cityName, int distanceKm, int minutesFromStart) {
    public record Input(UUID terminalId, int distanceKm, int minutesFromStart) {
    }
}
