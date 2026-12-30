package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.models.Fare;
import com.roysitumorang.busify.models.Route;
import com.roysitumorang.busify.models.RouteStop;
import com.roysitumorang.busify.router.RequestBody;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Reads the bodies of the route and fare routes. */
public final class RouteSanitizer {
    private static final int MAXIMUM_STOPS = 50;

    private RouteSanitizer() {
    }

    public static Route.Input route(RequestBody body) {
        List<RouteStop.Input> stops = new ArrayList<>();
        for (RequestBody stop : body.children("stops", 2, MAXIMUM_STOPS)) {
            stops.add(new RouteStop.Input(
                    stop.uuid("terminal_id"),
                    stop.integer("distance_km", 0, 10_000),
                    stop.integer("minutes_from_start", 0, 10_080)));
        }
        Route.Input input = new Route.Input(body.text("code", 20), body.text("name", 100), stops);
        // RTE-01
        body.require(
                stops.isEmpty() || Route.areStopsInOrder(stops),
                "stops",
                "must start at 0 km and 0 minutes, and both must grow at every stop");
        body.finish();
        return input;
    }

    public static Fare.Input fare(RequestBody body) {
        Fare.Input input = new Fare.Input(
                body.uuid("bus_type_id"),
                body.integer("from_stop", 1, MAXIMUM_STOPS),
                body.integer("to_stop", 1, MAXIMUM_STOPS),
                body.number("price", 1, 1_000_000_000),
                body.date("valid_from"),
                body.optionalDate("valid_until"));
        body.require(input.fromStop() < input.toStop(), "to_stop", "must be after from_stop");
        body.require(
                input.validFrom() == null || input.validUntil() == null
                        || !input.validUntil().isBefore(input.validFrom()),
                "valid_until",
                "must not be before valid_from");
        body.finish();
        return input;
    }

    public static LocalDate fareEnd(RequestBody body) {
        LocalDate validUntil = body.date("valid_until");
        body.finish();
        return validUntil;
    }
}
