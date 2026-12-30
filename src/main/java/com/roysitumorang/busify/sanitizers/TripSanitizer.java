package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.models.Trip;
import com.roysitumorang.busify.router.RequestBody;
import java.util.ArrayList;
import java.util.List;

/** Reads the bodies of the trip routes. */
public final class TripSanitizer {
    private static final int MAXIMUM_CREW = 6;

    private TripSanitizer() {
    }

    public static Trip.Input trip(RequestBody body) {
        Trip.Input input = new Trip.Input(
                body.uuid("route_id"), body.uuid("bus_id"), body.time("departure_at"), crew(body));
        body.finish();
        return input;
    }

    public static Trip.Assignment assignment(RequestBody body) {
        Trip.Assignment assignment = new Trip.Assignment(body.uuid("bus_id"), crew(body));
        body.finish();
        return assignment;
    }

    private static List<Trip.CrewInput> crew(RequestBody body) {
        List<Trip.CrewInput> crew = new ArrayList<>();
        for (RequestBody member : body.children("crew", 1, MAXIMUM_CREW)) {
            crew.add(new Trip.CrewInput(member.uuid("employee_id"), member.choice("duty", Trip.Duty.class)));
        }
        // TRP-04
        body.require(
                crew.isEmpty() || crew.stream().anyMatch(member -> member.duty() == Trip.Duty.DRIVER),
                "crew",
                "must have a driver");
        return crew;
    }
}
