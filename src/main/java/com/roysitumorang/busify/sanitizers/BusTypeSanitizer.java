package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.models.BusType;
import com.roysitumorang.busify.models.SeatPlan;
import com.roysitumorang.busify.router.RequestBody;

/** Reads the bodies of the bus type routes. */
public final class BusTypeSanitizer {
    private BusTypeSanitizer() {
    }

    public static BusType.Input busType(RequestBody body) {
        SeatPlan plan = new SeatPlan(
                body.integer("row_count", 1, 20),
                body.integer("left_seats", 1, 3),
                body.integer("right_seats", 1, 3),
                body.integer("back_row_seats", 0, 7),
                body.texts("removed_seats", 3).stream().map(String::toUpperCase).distinct().sorted().toList());
        BusType.Input input = new BusType.Input(
                body.text("name", 100), plan, body.texts("facilities", 30).stream().distinct().toList());
        // MST-03
        body.require(
                plan.unknownRemovedSeats().isEmpty(),
                "removed_seats",
                "not in the seat plan: " + String.join(", ", plan.unknownRemovedSeats()));
        body.require(!plan.seatNumbers().isEmpty(), "removed_seats", "must leave at least one seat");
        body.require(
                BusType.FACILITIES.containsAll(input.facilities()),
                "facilities",
                "must be some of " + String.join(", ", BusType.FACILITIES));
        body.finish();
        return input;
    }
}
