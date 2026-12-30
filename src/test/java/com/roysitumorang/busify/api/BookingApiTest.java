package com.roysitumorang.busify.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.roysitumorang.busify.models.Role;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** docs/specs/10-bookings.md and docs/specs/12-reports.md, through the API. */
class BookingApiTest extends CompanyApiTest {
    private String busType;
    private String firstCity;
    private String secondCity;
    private String thirdCity;
    private String routeId;
    private String ticketing;

    @BeforeAll
    void createMasterData() {
        busType = createBusType();
        firstCity = createCity();
        secondCity = createCity();
        thirdCity = createCity();
        routeId = post(owner, "/v1/routes", route(firstCity, secondCity, thirdCity)).expect(201).id();
        addFare(routeId, busType, 1, 2, 50_000);
        addFare(routeId, busType, 2, 3, 80_000);
        addFare(routeId, busType, 1, 3, 120_000);
        ticketing = signInAs(Role.TICKETING, null);
    }

    @BeforeEach
    void resetClock() {
        CLOCK.set(TestServer.START);
    }

    /** A trip on the day after tomorrow at 08:00. */
    private String createTrip() {
        return createTrip("2027-06-04T08:00:00+07:00", createDriver());
    }

    private String createTrip(String departureAt, String driverId) {
        return post(ticketing, "/v1/trips", trip(routeId, createBus(busType), driverId, departureAt))
                .expect(201).get("trip").get("id").asText();
    }

    private Map<String, Object> booking(String tripId, int fromStop, int toStop, String... seats) {
        List<Object> passengers = new ArrayList<>();
        for (String seat : seats) {
            passengers.add(body("seat_number", seat, "name", "Passenger " + seat));
        }
        return body("trip_id", tripId, "from_stop", fromStop, "to_stop", toStop, "contact_name", "Siti",
                "contact_phone", "08123456789", "passengers", passengers);
    }

    private String book(String tripId, int fromStop, int toStop, String... seats) {
        return post(ticketing, "/v1/bookings", booking(tripId, fromStop, toStop, seats))
                .expect(201).get("booking").get("id").asText();
    }

    private Answer pay(String bookingId, long amount) {
        return post(ticketing, "/v1/bookings/" + bookingId + "/pay", body("method", "cash", "amount", amount));
    }

    private Answer cancel(String bookingId) {
        return post(ticketing, "/v1/bookings/" + bookingId + "/cancel", body(
                "reason", "changed plans", "refund_method", "cash"));
    }

    @Test
    @DisplayName("BKG-01: a journey is on sale until the bus leaves the passenger's stop")
    void saleEnds() {
        String trip = createTrip("2027-06-02T10:00:00+07:00", createDriver());
        CLOCK.set(Instant.parse("2027-06-02T02:59:00Z"));
        book(trip, 1, 2, "1A");
        CLOCK.set(Instant.parse("2027-06-02T03:00:00Z"));
        post(ticketing, "/v1/bookings", booking(trip, 1, 2, "1B")).expect(422, "isn't on sale any more");
        post(ticketing, "/v1/trips/" + trip + "/board", null).expect(200);
        post(ticketing, "/v1/trips/" + trip + "/depart", null).expect(200);
        // the second stop is two hours away
        book(trip, 2, 3, "1B");
        CLOCK.set(Instant.parse("2027-06-02T05:00:00Z"));
        post(ticketing, "/v1/bookings", booking(trip, 2, 3, "1C")).expect(422, "isn't on sale any more");
    }

    @Test
    @DisplayName("BKG-02, BKG-04: seats the bus has, at a fare that exists")
    void seatsAndFares() {
        String trip = createTrip();
        post(ticketing, "/v1/bookings", booking(trip, 1, 3, "4A")).expect(422, "the bus has no seat 4A");
        post(ticketing, "/v1/bookings", booking(trip, 1, 3, "1A", "1a")).expect(400, "their own seat");
        post(ticketing, "/v1/bookings", booking(trip, 1, 4, "1A")).expect(422, "no stop 4");
        post(ticketing, "/v1/bookings", booking(trip, 2, 2, "1A")).expect(422, "after from_stop");
        Answer created = post(ticketing, "/v1/bookings", booking(trip, 1, 3, "1A", "1B")).expect(201);
        assertEquals(240_000, created.get("booking").get("total_amount").asLong());
        assertEquals("held", created.get("booking").get("status").asText());

        String withoutFare = createRoute();
        String other = post(ticketing, "/v1/trips", trip(
                withoutFare, createBus(busType), createDriver(), "2027-06-04T08:00:00+07:00"))
                .expect(201).get("trip").get("id").asText();
        post(ticketing, "/v1/bookings", booking(other, 1, 2, "1A")).expect(422, "no fare yet");
    }

    @Test
    @DisplayName("BKG-03: a seat is sold once per part of the route")
    void seatPerSegment() {
        String trip = createTrip();
        book(trip, 1, 2, "2A");
        book(trip, 2, 3, "2A");
        post(ticketing, "/v1/bookings", booking(trip, 1, 3, "2B", "2A")).expect(422, "a seat was just taken");
        // the refused booking took nothing
        book(trip, 1, 3, "2B");
        JsonNode seats = get(ticketing, "/v1/trips/" + trip + "/seats?from_stop=1&to_stop=2").expect(200).data();
        assertEquals(12, seats.size());
        assertEquals("1A", seats.get(0).get("seat_number").asText());
        assertTrue(seats.get(0).get("is_available").asBoolean());
        assertFalse(seats.get(4).get("is_available").asBoolean());
    }

    @Test
    @DisplayName("BKG-03: twenty counters want the same seat at once, and one gets it")
    void oneCounterWins() throws Exception {
        String trip = createTrip();
        AtomicInteger sold = new AtomicInteger();
        AtomicInteger refused = new AtomicInteger();
        try (ExecutorService counters = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int counter = 0; counter < 20; counter++) {
                counters.submit(() -> {
                    int status = post(ticketing, "/v1/bookings", booking(trip, 1, 3, "3A")).status();
                    (status == 201 ? sold : status == 422 ? refused : new AtomicInteger()).incrementAndGet();
                });
            }
        }
        assertEquals(1, sold.get());
        assertEquals(19, refused.get());
    }

    @Test
    @DisplayName("BKG-05, BKG-06: an unpaid booking expires, and a payment must be exact")
    void holdsExpire() {
        String trip = createTrip();
        String booking = book(trip, 1, 3, "1A");
        pay(booking, 100_000).expect(422, "must be exactly 120000");
        post(ticketing, "/v1/bookings/" + booking + "/pay", body("method", "bank_transfer", "amount", 120_000))
                .expect(400, "reference");
        CLOCK.advance(Duration.ofMinutes(30));
        pay(booking, 120_000).expect(422, "the booking has expired");
        // the seat is free without waiting for the task that runs every minute
        String next = book(trip, 1, 3, "1A");
        assertEquals("expired", get(ticketing, "/v1/bookings/" + booking).get("booking").get("status").asText());
        pay(next, 120_000).expect(200);
        pay(next, 120_000).expect(422, "already paid");
        String code = get(ticketing, "/v1/bookings/" + next).get("booking").get("code").asText();
        assertEquals(1, get(ticketing, "/v1/bookings?code=" + code.toLowerCase()).get("total").asInt());
    }

    @Test
    @DisplayName("BKG-07: the refund depends on the time left")
    void refunds() {
        String trip = createTrip();
        String early = book(trip, 1, 3, "1A");
        String late = book(trip, 1, 3, "1B");
        String tooLate = book(trip, 1, 3, "1C");
        String gone = book(trip, 1, 3, "1D");
        for (String booking : List.of(early, late, tooLate, gone)) {
            pay(booking, 120_000).expect(200);
        }
        assertEquals(120_000, cancel(early).expect(200).get("booking").get("refund_amount").asLong());
        CLOCK.set(Instant.parse("2027-06-03T02:00:00Z"));
        Answer withFee = cancel(late).expect(200);
        assertEquals(90_000, withFee.get("booking").get("refund_amount").asLong());
        assertEquals("refund", withFee.get("payments").get(1).get("kind").asText());
        CLOCK.set(Instant.parse("2027-06-03T23:30:00Z"));
        Answer without = cancel(tooLate).expect(200);
        assertEquals(0, without.get("booking").get("refund_amount").asLong());
        assertEquals(1, without.get("payments").size());
        cancel(tooLate).expect(422, "already cancelled");
        CLOCK.set(Instant.parse("2027-06-04T01:00:00Z"));
        cancel(gone).expect(422, "the bus has already left");
    }

    @Test
    @DisplayName("BKG-08: only a paid passenger boards, once, while the trip is boarding")
    void boarding() {
        String driverId = createDriver();
        String driver = signInAs(Role.DRIVER, driverId);
        String trip = createTrip("2027-06-04T08:00:00+07:00", driverId);
        String paid = book(trip, 1, 3, "1A");
        pay(paid, 120_000).expect(200);
        String held = book(trip, 1, 3, "1B");
        String ticket = get(ticketing, "/v1/bookings/" + paid).get("tickets").get(0).get("id").asText();
        String heldTicket = get(ticketing, "/v1/bookings/" + held).get("tickets").get(0).get("id").asText();
        post(driver, "/v1/tickets/" + ticket + "/board", null).expect(422, "isn't boarding");
        post(driver, "/v1/trips/" + trip + "/board", null).expect(200);
        post(driver, "/v1/tickets/" + heldTicket + "/board", null).expect(422, "held, not paid");
        post(signInAs(Role.DRIVER, createDriver()), "/v1/tickets/" + ticket + "/board", null).expect(404);
        post(driver, "/v1/tickets/" + ticket + "/board", null).expect(200);
        post(driver, "/v1/tickets/" + ticket + "/board", null).expect(422, "boarded, not paid");
        cancel(paid).expect(422, "already on board");
        assertEquals(1, get(driver, "/v1/trips/" + trip + "/manifest").expect(200).data().size());
    }

    @Test
    @DisplayName("TRP-09: a cancelled trip gives everyone everything back")
    void cancelledTrip() {
        String trip = createTrip();
        String paid = book(trip, 1, 3, "1A", "1B");
        pay(paid, 240_000).expect(200);
        String held = book(trip, 1, 2, "2A");
        CLOCK.set(Instant.parse("2027-06-04T00:30:00Z"));
        post(ticketing, "/v1/trips/" + trip + "/cancel", body("reason", "landslide")).expect(200);
        assertEquals(240_000, get(ticketing, "/v1/bookings/" + paid).get("booking").get("refund_amount").asLong());
        assertEquals("cancelled", get(ticketing, "/v1/bookings/" + held).get("booking").get("status").asText());
        post(ticketing, "/v1/bookings", booking(trip, 1, 3, "3A")).expect(422, "isn't on sale any more");
    }

    @Test
    @DisplayName("BKG-10: the search shows journeys from city to city with price and free seats")
    void search() {
        String trip = createTrip("2027-06-25T20:00:00+07:00", createDriver());
        book(trip, 1, 2, "1A", "1B");
        String path = "/v1/trips/search?from_city_id=" + secondCity + "&to_city_id=" + thirdCity + "&date=2027-06-25";
        JsonNode offers = get(ticketing, path).expect(200).data();
        assertEquals(1, offers.size());
        assertEquals("2027-06-25T15:00:00Z", offers.get(0).get("departure_at").asText());
        assertEquals(80_000, offers.get(0).get("price").asLong());
        assertEquals(12, offers.get(0).get("available_seats").asInt());
        JsonNode whole = get(ticketing, "/v1/trips/search?from_city_id=" + firstCity + "&to_city_id=" + thirdCity
                + "&date=2027-06-25").data();
        assertEquals(10, whole.get(0).get("available_seats").asInt());
        assertEquals(0, get(ticketing, path.replace("06-25", "06-26")).data().size());
        get(ticketing, "/v1/trips/search?date=2027-06-25").expect(400, "from_city_id: is required");
    }

    @Test
    @DisplayName("BKG-11: a booking is found by a part of the name, whatever its case")
    void nameSearch() {
        String trip = createTrip();
        post(ticketing, "/v1/bookings", with(booking(trip, 1, 3, "1A"), "contact_name", "Ompu Raja 100%")).expect(201);
        assertEquals(1, get(ticketing, "/v1/bookings?q=RAJA").expect(200).get("total").asInt());
        assertEquals(1, get(ticketing, "/v1/bookings?q=100%25&trip_id=" + trip).expect(200).get("total").asInt());
        assertEquals(0, get(ticketing, "/v1/bookings?q=r_ja").expect(200).get("total").asInt());
        get(ticketing, "/v1/bookings?q=ra").expect(400, "at least 3 characters");
    }

    @Test
    @DisplayName("RPT-01, RPT-02, RPT-03: sales, occupancy and bus costs follow the events")
    void reports() {
        String route = post(owner, "/v1/routes", route(createCity(), createCity(), createCity())).expect(201).id();
        addFare(route, busType, 1, 2, 50_000);
        addFare(route, busType, 1, 3, 120_000);
        String bus = createBus(busType);
        String trip = post(ticketing, "/v1/trips", trip(route, bus, createDriver(), "2027-06-02T10:00:00+07:00"))
                .expect(201).get("trip").get("id").asText();
        String whole = book(trip, 1, 3, "1A", "1B", "1C");
        String half = book(trip, 1, 2, "2A");
        String cancelled = book(trip, 1, 2, "2B");
        pay(whole, 360_000).expect(200);
        pay(half, 50_000).expect(200);
        pay(cancelled, 50_000).expect(200);
        cancel(cancelled).expect(200);
        eventually("the sales are in the report", () -> {
            JsonNode sales = findRow("/v1/reports/sales?from=2027-06-02&until=2027-06-02", route);
            return sales != null
                    && sales.get("tickets_sold").asInt() == 5
                    && sales.get("tickets_refunded").asInt() == 1
                    && sales.get("sales_amount").asLong() == 460_000
                    // cancelled exactly 2 hours before: the price less 25%
                    && sales.get("refund_amount").asLong() == 37_500
                    && sales.get("net_amount").asLong() == 422_500;
        });
        for (String step : List.of("board", "depart", "arrive")) {
            post(ticketing, "/v1/trips/" + trip + "/" + step, null).expect(200);
        }
        eventually("the trip is in the report", () -> {
            JsonNode occupancy = findRow("/v1/reports/occupancy?from=2027-06-02&until=2027-06-02", route);
            // 3 × 300 km + 1 × 100 km of 12 × 300 km
            return occupancy != null && occupancy.get("occupancy_percent").asDouble() == 27.8
                    && occupancy.get("tickets_sold").asInt() == 4;
        });
        get(ticketing, "/v1/reports/bus_costs?from=2027-06-01&until=2027-06-30").expect(403);
        assertTrue(get(owner, "/v1/reports/bus_costs?from=2027-06-01&until=2027-06-30").expect(200).raw().contains(bus));
        get(ticketing, "/v1/reports/sales?from=2027-06-02&until=2027-06-01").expect(400, "until");
    }

    private JsonNode findRow(String path, String routeId) {
        for (JsonNode row : get(ticketing, path).expect(200).data()) {
            if (row.get("route_id").asText().equals(routeId)) {
                return row;
            }
        }
        return null;
    }
}
