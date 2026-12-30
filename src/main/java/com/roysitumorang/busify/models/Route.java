package com.roysitumorang.busify.models;

import com.roysitumorang.busify.helper.ApplicationException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record Route(
        UUID id, String code, String name, List<RouteStop> stops, Instant createdAt, Instant updatedAt) {

    public record Input(String code, String name, List<RouteStop.Input> stops) {
    }

    /** RTE-01: starts at 0 km and 0 minutes, then both grow at every stop. */
    public static boolean areStopsInOrder(List<RouteStop.Input> stops) {
        if (stops.size() < 2 || stops.getFirst().distanceKm() != 0 || stops.getFirst().minutesFromStart() != 0) {
            return false;
        }
        for (int index = 1; index < stops.size(); index++) {
            RouteStop.Input previous = stops.get(index - 1);
            RouteStop.Input stop = stops.get(index);
            if (stop.distanceKm() <= previous.distanceKm() || stop.minutesFromStart() <= previous.minutesFromStart()) {
                return false;
            }
        }
        return true;
    }

    /** Whether the input keeps the stops as they are. */
    public boolean hasSameStops(List<RouteStop.Input> inputs) {
        return inputs.equals(stops.stream()
                .map(stop -> new RouteStop.Input(stop.terminalId(), stop.distanceKm(), stop.minutesFromStart()))
                .toList());
    }

    public RouteStop stop(int stopOrder) {
        if (stopOrder < 1 || stopOrder > stops.size()) {
            throw ApplicationException.ruleBroken("the route has no stop " + stopOrder);
        }
        return stops.get(stopOrder - 1);
    }

    public RouteStop lastStop() {
        return stops.getLast();
    }

    public int distanceBetween(int fromStop, int toStop) {
        return stop(toStop).distanceKm() - stop(fromStop).distanceKm();
    }
}
