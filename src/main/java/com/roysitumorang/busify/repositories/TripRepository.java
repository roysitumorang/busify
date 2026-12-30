package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Trip;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Tables trips and trip_crews. */
public final class TripRepository {
    private static final String COLUMNS = """
            trips.id, trips.route_id, routes.code AS route_code, routes.name AS route_name, trips.bus_id
            , buses.registration_number, trips.bus_type_id, bus_types.name AS bus_type_name, bus_types.capacity
            , trips.departure_at, trips.arrival_at, trips.departure_date, trips.status, trips.departed_at
            , trips.arrived_at, trips.cancellation_reason, trips.created_at, trips.updated_at""";
    private static final String JOINS = """
            JOIN routes ON routes.id = trips.route_id
            JOIN buses ON buses.id = trips.bus_id
            JOIN bus_types ON bus_types.id = trips.bus_type_id""";
    private static final PageQuery PAGE = new PageQuery("trips", COLUMNS, JOINS, "trips.departure_at, trips.id");

    public Page<Trip> findTrips(SqlSession session, Trip.Filter filter, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .addIfPresent("trips.departure_date = ?", filter.date())
                .addIfPresent("trips.route_id = ?", filter.routeId())
                .addIfPresent("trips.bus_id = ?", filter.busId())
                .addIfPresent("trips.status = ?", filter.status())
                .addIfPresent(
                        """
                        EXISTS (
                            SELECT 1 FROM trip_crews WHERE trip_crews.trip_id = trips.id AND trip_crews.employee_id = ?
                        )""",
                        filter.employeeId());
        return PAGE.find(session, conditions, page, TripRepository::map);
    }

    public Optional<Trip> findTrip(SqlSession session, UUID id) {
        return findOne(session, id, "");
    }

    /** Makes other changes of the trip wait: for a change of its status or its bus. */
    public Optional<Trip> lockTrip(SqlSession session, UUID id) {
        return findOne(session, id, " FOR UPDATE OF trips");
    }

    /** Keeps the trip as it is while selling a seat, without making other sales wait. */
    public Optional<Trip> lockTripForSale(SqlSession session, UUID id) {
        return findOne(session, id, " FOR SHARE OF trips");
    }

    private static Optional<Trip> findOne(SqlSession session, UUID id, String lock) {
        return session.findOne(
                TripRepository::map, "SELECT " + COLUMNS + " FROM trips " + JOINS + " WHERE trips.id = $1" + lock, id);
    }

    public List<Trip.CrewMember> findCrew(SqlSession session, UUID tripId) {
        return session.findAll(
                row -> new Trip.CrewMember(
                        row.uuid("employee_id"),
                        row.text("employee_number"),
                        row.text("full_name"),
                        row.choice("duty", Trip.Duty.class)),
                """
                SELECT trip_crews.employee_id, employees.employee_number, employees.full_name, trip_crews.duty
                FROM trip_crews
                JOIN employees ON employees.id = trip_crews.employee_id
                WHERE trip_crews.trip_id = $1
                ORDER BY trip_crews.duty DESC, trip_crews.id""",
                tripId);
    }

    public boolean isInCrew(SqlSession session, UUID tripId, UUID employeeId) {
        return session.findOne(
                row -> true,
                "SELECT id FROM trip_crews WHERE trip_id = $1 AND employee_id = $2",
                tripId, employeeId).isPresent();
    }

    /** Whether the bus or someone of the crew is still on the road with another trip. */
    public boolean isBusOrCrewOnTheRoad(SqlSession session, UUID tripId, UUID busId) {
        return session.findOne(
                row -> true,
                """
                SELECT others.id
                FROM trips AS others
                LEFT JOIN trip_crews AS other_crews ON other_crews.trip_id = others.id
                LEFT JOIN trip_crews AS crews ON crews.employee_id = other_crews.employee_id AND crews.trip_id = $1
                WHERE others.status = 'departed' AND others.id <> $1 AND (others.bus_id = $2 OR crews.id IS NOT NULL)
                LIMIT 1""",
                tripId, busId).isPresent();
    }

    public UUID insert(
            SqlSession session,
            Trip.Input input,
            UUID busTypeId,
            Instant arrivalAt,
            LocalDate departureDate,
            UUID createdBy,
            Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO trips (
                    route_id, bus_id, bus_type_id, departure_at, arrival_at, departure_date, status
                    , created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, $3, $4, $5, $6, 'scheduled', $7, $8, $7, $8)
                RETURNING id""",
                input.routeId(), input.busId(), busTypeId, input.departureAt(), arrivalAt, departureDate, createdBy, now);
    }

    public void replaceCrew(SqlSession session, UUID tripId, List<Trip.CrewInput> crew) {
        session.execute("DELETE FROM trip_crews WHERE trip_id = $1", tripId);
        for (Trip.CrewInput member : crew) {
            session.execute(
                    "INSERT INTO trip_crews (trip_id, employee_id, duty) VALUES ($1, $2, $3)",
                    tripId, member.employeeId(), member.duty());
        }
    }

    public void updateBus(SqlSession session, UUID id, UUID busId, UUID updatedBy, Instant now) {
        session.execute(
                "UPDATE trips SET bus_id = $1, updated_by = $2, updated_at = $3 WHERE id = $4",
                busId, updatedBy, now, id);
    }

    public void updateStatus(SqlSession session, UUID id, Trip.Status status, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE trips SET
                    status = $1
                    , departed_at = CASE WHEN $1 = 'departed' THEN $2 ELSE departed_at END
                    , arrived_at = CASE WHEN $1 = 'arrived' THEN $2 ELSE arrived_at END
                    , updated_by = $3
                    , updated_at = $2
                WHERE id = $4""",
                status, now, updatedBy, id);
    }

    public void cancel(SqlSession session, UUID id, String reason, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE trips SET status = 'cancelled', cancellation_reason = $1, updated_by = $2, updated_at = $3
                WHERE id = $4""",
                reason, updatedBy, now, id);
    }

    /**
     * Journeys between two cities that leave the first one between {@code from} and {@code until}. A trip appears
     * once for each pair of stops in the two cities that has a fare.
     *
     * @param earliestTrip no trip that started before this can still pass the city (a route lasts at most 7 days)
     */
    public List<Trip.Offer> findOffers(
            SqlSession session, UUID fromCityId, UUID toCityId, Instant from, Instant until, Instant earliestTrip) {
        return session.findAll(
                row -> new Trip.Offer(
                        row.uuid("trip_id"),
                        row.text("route_name"),
                        row.text("bus_type_name"),
                        row.texts("facilities"),
                        row.integer("from_stop"),
                        row.text("from_terminal"),
                        row.integer("to_stop"),
                        row.text("to_terminal"),
                        row.time("departure_at"),
                        row.time("arrival_at"),
                        row.number("price"),
                        Math.toIntExact(row.number("available_seats"))),
                """
                SELECT trips.id AS trip_id
                    , routes.name AS route_name
                    , bus_types.name AS bus_type_name
                    , bus_types.facilities
                    , origins.stop_order AS from_stop
                    , origin_terminals.name AS from_terminal
                    , destinations.stop_order AS to_stop
                    , destination_terminals.name AS to_terminal
                    , trips.departure_at + origins.minutes_from_start * 60000000000 AS departure_at
                    , trips.departure_at + destinations.minutes_from_start * 60000000000 AS arrival_at
                    , fares.price
                    , bus_types.capacity - count(DISTINCT tickets.seat_number) AS available_seats
                FROM trips
                JOIN routes ON routes.id = trips.route_id
                JOIN bus_types ON bus_types.id = trips.bus_type_id
                JOIN route_stops AS origins ON origins.route_id = trips.route_id
                JOIN terminals AS origin_terminals
                    ON origin_terminals.id = origins.terminal_id AND origin_terminals.city_id = $1
                JOIN route_stops AS destinations
                    ON destinations.route_id = trips.route_id AND destinations.stop_order > origins.stop_order
                JOIN terminals AS destination_terminals
                    ON destination_terminals.id = destinations.terminal_id AND destination_terminals.city_id = $2
                JOIN fares
                    ON fares.route_id = trips.route_id
                    AND fares.bus_type_id = trips.bus_type_id
                    AND fares.from_stop = origins.stop_order
                    AND fares.to_stop = destinations.stop_order
                    AND fares.valid_during @> trips.departure_date
                LEFT JOIN tickets
                    ON tickets.trip_id = trips.id
                    AND tickets.segment && int4range(origins.stop_order, destinations.stop_order)
                    AND tickets.status IN ('held', 'paid', 'boarded')
                WHERE trips.departure_at >= $5
                    AND trips.departure_at < $4
                    AND trips.departure_at + origins.minutes_from_start * 60000000000 >= $3
                    AND trips.departure_at + origins.minutes_from_start * 60000000000 < $4
                    AND (
                        trips.status IN ('scheduled', 'boarding')
                        OR (trips.status = 'departed' AND origins.stop_order > 1)
                    )
                GROUP BY trips.id, routes.id, bus_types.id, origins.id, origin_terminals.id, destinations.id
                    , destination_terminals.id, fares.id
                ORDER BY departure_at, trips.id""",
                fromCityId, toCityId, from, until, earliestTrip);
    }

    private static Trip map(ResultRow row) {
        return new Trip(
                row.uuid("id"),
                row.uuid("route_id"),
                row.text("route_code"),
                row.text("route_name"),
                row.uuid("bus_id"),
                row.text("registration_number"),
                row.uuid("bus_type_id"),
                row.text("bus_type_name"),
                row.integer("capacity"),
                row.time("departure_at"),
                row.time("arrival_at"),
                row.date("departure_date"),
                row.choice("status", Trip.Status.class),
                row.time("departed_at"),
                row.time("arrived_at"),
                row.text("cancellation_reason"),
                row.time("created_at"),
                row.time("updated_at"));
    }
}
