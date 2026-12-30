package com.roysitumorang.busify.api;

import com.roysitumorang.busify.models.Role;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;

/** Adds what tests of bookings and payments need: a route with a fare, and trips to sell. */
abstract class TicketingApiTest extends CompanyApiTest {
    protected static final long PRICE = 120_000;

    protected String busType;
    protected String routeId;
    protected String ticketing;

    @BeforeAll
    void createRouteWithFare() {
        busType = createBusType();
        routeId = createRoute();
        addFare(routeId, busType, 1, 3, PRICE);
        ticketing = signInAs(Role.TICKETING, null);
    }

    @BeforeEach
    void resetClockAndServices() {
        CLOCK.set(TestServer.START);
        TestServer.SERVICES.emailStatus = 202;
        TestServer.SERVICES.kaseraStatus = "pending";
    }

    protected String createTrip(String driverId) {
        return post(ticketing, "/v1/trips", trip(
                routeId, createBus(busType), driverId, "2027-06-04T08:00:00+07:00"))
                .expect(201).get("trip").get("id").asText();
    }

    protected String book(String tripId, String seat, String email) {
        return post(ticketing, "/v1/bookings", body(
                "trip_id", tripId, "from_stop", 1, "to_stop", 3, "contact_name", "Siti <b>Aminah</b>",
                "contact_phone", "08123456789", "contact_email", email,
                "passengers", List.of(body("seat_number", seat, "name", "Siti")))).expect(201)
                .get("booking").get("id").asText();
    }

    protected String statusOf(String bookingId) {
        return get(ticketing, "/v1/bookings/" + bookingId).get("booking").get("status").asText();
    }
}
