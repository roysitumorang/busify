package com.roysitumorang.busify.api;

import com.roysitumorang.busify.models.Role;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** docs/specs/08-routes-and-fares.md and docs/specs/09-trips.md, through the API. */
class TripApiTest extends CompanyApiTest {
    private String busType;
    private String routeId;
    private String ticketing;

    @BeforeAll
    void createMasterData() {
        busType = createBusType();
        routeId = createRoute();
        ticketing = signInAs(Role.TICKETING, null);
    }

    private String createTrip(String busId, String driverId, String departureAt) {
        return post(ticketing, "/v1/trips", trip(routeId, busId, driverId, departureAt))
                .expect(201).get("trip").get("id").asText();
    }

    @Test
    @DisplayName("RTE-02, RTE-03, RTE-04: what a route in use still allows")
    void routes() {
        Map<String, Object> body = route(createCity(), createCity(), createCity());
        String id = post(owner, "/v1/routes", body).expect(201).id();
        post(ticketing, "/v1/routes", body).expect(403);
        addFare(id, busType, 1, 3, 100_000);
        String path = "/v1/routes/" + id + "/fares";
        Map<String, Object> fare = body("bus_type_id", busType, "from_stop", 1, "to_stop", 3, "price", 120_000,
                "valid_from", "2027-07-01");
        post(owner, path, fare).expect(422, "already exists in that period");
        String old = get(ticketing, path).data().get(0).get("id").asText();
        put(owner, "/v1/fares/" + old + "/end", body("valid_until", "2027-06-30")).expect(200);
        post(owner, path, fare).expect(201);
        post(owner, path, with(fare, "to_stop", 4)).expect(422, "the route has no stop 4");

        put(owner, "/v1/routes/" + id, with(body, "name", "Renamed")).expect(200);
        List<?> stops = (List<?>) body.get("stops");
        put(owner, "/v1/routes/" + id, with(body, "stops", stops.subList(0, 2))).expect(422, "the stops can't change");

        String bus = createBus(busType);
        String trip = post(ticketing, "/v1/trips", trip(id, bus, createDriver(), "2027-06-05T08:00:00+07:00"))
                .expect(201).get("trip").get("id").asText();
        delete(owner, "/v1/routes/" + id).expect(422, "still has trips to finish");
        post(ticketing, "/v1/trips/" + trip + "/cancel", body("reason", "no passengers")).expect(200);
        delete(owner, "/v1/routes/" + id).expect(204);
        // the cancelled trip still shows its stops
        assertEquals(3, get(ticketing, "/v1/trips/" + trip).expect(200).get("stops").size());
    }

    @Test
    @DisplayName("TRP-01, TRP-02: a departure in the future, with a bus whose papers are valid until it arrives")
    void busMustBeReady() {
        String driver = createDriver();
        String bus = createBusWithoutDocuments(busType);
        Map<String, Object> trip = trip(routeId, bus, driver, "2027-06-10T22:00:00+07:00");
        post(ticketing, "/v1/trips", trip).expect(422, "no valid stnk, kir, insurance on 2027-06-11");
        addDocument(bus, "stnk", LocalDate.of(2028, 1, 1));
        addDocument(bus, "insurance", LocalDate.of(2028, 1, 1));
        addDocument(bus, "kir", LocalDate.of(2027, 6, 10));
        post(ticketing, "/v1/trips", trip).expect(422, "no valid kir on 2027-06-11");
        addDocument(bus, "kir", LocalDate.of(2027, 6, 11));
        post(ticketing, "/v1/trips", with(trip, "departure_at", "2027-06-02T07:59:00+07:00")).expect(422, "in the future");
        Answer created = post(ticketing, "/v1/trips", trip).expect(201);
        assertEquals("2027-06-10T21:00:00Z", created.get("trip").get("arrival_at").asText());
    }

    @Test
    @DisplayName("TRP-03: a bus is on one trip at a time, with an hour in between, and not in the workshop")
    void busIsOnOneTrip() {
        String bus = createBus(busType);
        createTrip(bus, createDriver(), "2027-06-12T08:00:00+07:00");
        post(ticketing, "/v1/trips", trip(routeId, bus, createDriver(), "2027-06-12T14:59:00+07:00"))
                .expect(422, "the bus has another trip or a work order");
        createTrip(bus, createDriver(), "2027-06-12T15:00:00+07:00");
        post(owner, "/v1/work_orders", body("bus_id", bus, "work_type", "repair", "description", "Door",
                "planned_start_at", "2027-06-13T08:00:00+07:00", "planned_end_at", "2027-06-13T12:00:00+07:00")).expect(201);
        post(ticketing, "/v1/trips", trip(routeId, bus, createDriver(), "2027-06-13T11:00:00+07:00"))
                .expect(422, "the bus has another trip or a work order");
    }

    @Test
    @DisplayName("TRP-04, LEV-02, HR-05: a driver with a licence who isn't on leave or on another trip")
    void crewMustBeReady() {
        String departure = "2027-06-14T08:00:00+07:00";
        String driver = createEmployee("driver");
        post(ticketing, "/v1/trips", trip(routeId, createBus(busType), driver, departure))
                .expect(422, "has no valid B1 Umum or B2 Umum licence on 2027-06-14");
        addLicence(driver, "a", LocalDate.of(2030, 1, 1));
        addLicence(driver, "b1_umum", LocalDate.of(2027, 6, 13));
        post(ticketing, "/v1/trips", trip(routeId, createBus(busType), driver, departure)).expect(422, "licence");
        addLicence(driver, "b1_umum", LocalDate.of(2030, 1, 1));
        createTrip(createBus(busType), driver, departure);
        post(ticketing, "/v1/trips", trip(routeId, createBus(busType), driver, "2027-06-14T10:00:00+07:00"))
                .expect(422, "the employee has another trip or a leave");

        String resting = createDriver();
        String leave = post(owner, "/v1/employees/" + resting + "/leaves", body(
                "leave_type", "annual", "starts_on", "2027-06-14", "ends_on", "2027-06-14", "reason", "rest"))
                .expect(201).id();
        post(owner, "/v1/leaves/" + leave + "/approve", null).expect(200);
        post(ticketing, "/v1/trips", trip(routeId, createBus(busType), resting, departure))
                .expect(422, "the employee has another trip or a leave");

        post(ticketing, "/v1/trips", trip(routeId, createBus(busType), createEmployee("office"), departure))
                .expect(422, "isn't a driver");
        post(ticketing, "/v1/trips", with(trip(routeId, createBus(busType), driver, departure), "crew", List.of(
                body("employee_id", createEmployee("conductor"), "duty", "conductor")))).expect(400, "must have a driver");
    }

    @Test
    @DisplayName("TRP-05, TRP-06, TRP-07: from boarding to arrival, by the driver of the trip")
    void tripFromStartToEnd() {
        CLOCK.set(TestServer.START);
        String bus = createBus(busType);
        String driverId = createDriver();
        String driver = signInAs(Role.DRIVER, driverId);
        String trip = createTrip(bus, driverId, "2027-06-02T09:00:00+07:00");
        assertEquals(1, get(driver, "/v1/trips/mine").expect(200).get("total").asInt());
        get(signInAs(Role.DRIVER, createDriver()), "/v1/trips/" + trip).expect(404);
        post(driver, "/v1/trips/" + trip + "/depart", null).expect(422, "scheduled can't become departed");
        post(driver, "/v1/trips/" + trip + "/board", null).expect(200);
        CLOCK.set(Instant.parse("2027-06-02T02:00:00Z"));
        post(driver, "/v1/trips/" + trip + "/depart", null).expect(200);
        // arrives an hour early: the bus is free after its turnaround, the driver at once
        CLOCK.set(Instant.parse("2027-06-02T07:00:00Z"));
        post(driver, "/v1/trips/" + trip + "/arrive", null).expect(200);
        createTrip(bus, driverId, "2027-06-02T15:00:00+07:00");
        eventually("the odometer has the distance of the trip", () ->
                get(owner, "/v1/buses/" + bus).get("odometer_km").asInt() == 1300);
        CLOCK.set(TestServer.START);
    }

    @Test
    @DisplayName("TRP-06: a bus in the workshop or on the road doesn't depart")
    void busThatIsntThereDoesntDepart() {
        CLOCK.set(TestServer.START);
        String bus = createBus(busType);
        String workOrder = post(owner, "/v1/work_orders", body("bus_id", bus, "work_type", "repair",
                "description", "Tyres", "planned_start_at", "2027-06-02T08:00:00+07:00",
                "planned_end_at", "2027-06-02T09:00:00+07:00")).expect(201).get("work_order").get("id").asText();
        post(owner, "/v1/work_orders/" + workOrder + "/start", null).expect(200);
        String trip = createTrip(bus, createDriver(), "2027-06-02T10:00:00+07:00");
        post(ticketing, "/v1/trips/" + trip + "/board", null).expect(200);
        // the work takes longer than planned
        CLOCK.set(Instant.parse("2027-06-02T03:00:00Z"));
        post(ticketing, "/v1/trips/" + trip + "/depart", null).expect(422, "still in the workshop");
        post(owner, "/v1/work_orders/" + workOrder + "/complete", body("odometer_km", 1000, "labor_cost", 0)).expect(200);
        post(ticketing, "/v1/trips/" + trip + "/depart", null).expect(200);

        String next = createTrip(bus, createDriver(), "2027-06-02T17:00:00+07:00");
        post(ticketing, "/v1/trips/" + next + "/board", null).expect(200);
        post(ticketing, "/v1/trips/" + next + "/depart", null).expect(422, "hasn't arrived from another trip");
        CLOCK.set(TestServer.START);
    }

    @Test
    @DisplayName("TRP-08: another bus of the same type takes over")
    void reassignment() {
        String broken = createBus(busType);
        String driver = createDriver();
        String trip = createTrip(broken, driver, "2027-06-20T08:00:00+07:00");
        List<?> crew = List.of(body("employee_id", driver, "duty", "driver"));
        put(ticketing, "/v1/trips/" + trip + "/assignment", body("bus_id", createBus(createBusType()), "crew", crew))
                .expect(422, "the new bus must be a");
        String spare = createBus(busType);
        put(ticketing, "/v1/trips/" + trip + "/assignment", body("bus_id", spare, "crew", crew)).expect(200);
        // the first bus is free again
        createTrip(broken, createDriver(), "2027-06-20T08:00:00+07:00");
    }

    @Test
    @DisplayName("MST-04: the seat plan of a bus type with trips can't change, its name can")
    void seatPlanStays() {
        Map<String, Object> body = body(
                "name", "Type " + next(), "row_count", 3, "left_seats", 2, "right_seats", 2, "back_row_seats", 0);
        String type = post(owner, "/v1/bus_types", body).expect(201).id();
        createTrip(createBus(type), createDriver(), "2027-06-21T08:00:00+07:00");
        put(owner, "/v1/bus_types/" + type, with(body, "row_count", 4)).expect(422, "the seat plan can't change");
        put(owner, "/v1/bus_types/" + type, with(body, "name", "Type " + next())).expect(200);
    }
}
