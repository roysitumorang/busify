package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.Fare;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Route;
import com.roysitumorang.busify.models.RouteStop;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/** Tables routes, route_stops and fares. */
public final class RouteRepository {
    private static final PageQuery PAGE = new PageQuery(
            "routes",
            "routes.id, routes.code, routes.name, routes.created_at, routes.updated_at",
            "",
            "routes.code, routes.id");
    private static final String FARE_COLUMNS = """
            fares.id, fares.route_id, fares.bus_type_id, bus_types.name AS bus_type_name, fares.from_stop
            , fares.to_stop, fares.price, lower(fares.valid_during) AS valid_from
            , upper(fares.valid_during) - 1 AS valid_until, fares.created_at, fares.updated_at""";
    private static final String FARE_FROM = " FROM fares JOIN bus_types ON bus_types.id = fares.bus_type_id ";

    /** A stop and the route it belongs to, to read the stops of several routes at once. */
    private record StopOfRoute(UUID routeId, RouteStop stop) {
    }

    public Page<Route> findRoutes(SqlSession session, String keyword, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .add("routes.deleted_at IS NULL")
                .addKeyword("routes.name", keyword);
        Page<Route> routes = PAGE.find(session, conditions, page, row -> map(row, List.of()));
        Map<UUID, List<RouteStop>> stops =
                findStops(session, routes.rows().stream().map(Route::id).toList());
        List<Route> rows = routes.rows().stream()
                .map(route -> new Route(
                        route.id(),
                        route.code(),
                        route.name(),
                        stops.getOrDefault(route.id(), List.of()),
                        route.createdAt(),
                        route.updatedAt()))
                .toList();
        return new Page<>(rows, routes.page(), routes.limit(), routes.pages(), routes.total());
    }

    /** Also finds a deleted route when {@code withDeleted}: old trips still need its stops. */
    public Optional<Route> findRoute(SqlSession session, UUID id, boolean withDeleted) {
        List<RouteStop> stops = findStops(session, List.of(id)).getOrDefault(id, List.of());
        return session.findOne(
                row -> map(row, stops),
                "SELECT id, code, name, created_at, updated_at FROM routes WHERE id = $1 AND ($2 OR deleted_at IS NULL)",
                id, withDeleted);
    }

    private static Map<UUID, List<RouteStop>> findStops(SqlSession session, List<UUID> routeIds) {
        if (routeIds.isEmpty()) {
            return Map.of();
        }
        return session.findAll(
                        row -> new StopOfRoute(row.uuid("route_id"), new RouteStop(
                                row.integer("stop_order"),
                                row.uuid("terminal_id"),
                                row.text("terminal_name"),
                                row.text("city_name"),
                                row.integer("distance_km"),
                                row.integer("minutes_from_start"))),
                        """
                        SELECT route_stops.route_id, route_stops.stop_order, route_stops.terminal_id
                            , terminals.name AS terminal_name, cities.name AS city_name, route_stops.distance_km
                            , route_stops.minutes_from_start
                        FROM route_stops
                        JOIN terminals ON terminals.id = route_stops.terminal_id
                        JOIN cities ON cities.id = terminals.city_id
                        WHERE route_stops.route_id = ANY($1)
                        ORDER BY route_stops.route_id, route_stops.stop_order""",
                        routeIds)
                .stream()
                .collect(Collectors.groupingBy(
                        StopOfRoute::routeId, Collectors.mapping(StopOfRoute::stop, Collectors.toList())));
    }

    public UUID insert(SqlSession session, Route.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO routes (code, name, created_by, created_at, updated_by, updated_at)
                VALUES ($1, $2, $3, $4, $3, $4)
                RETURNING id""",
                input.code(), input.name(), createdBy, now);
    }

    public void update(SqlSession session, UUID id, Route.Input input, UUID updatedBy, Instant now) {
        session.execute(
                "UPDATE routes SET code = $1, name = $2, updated_by = $3, updated_at = $4 WHERE id = $5",
                input.code(), input.name(), updatedBy, now, id);
    }

    public void replaceStops(SqlSession session, UUID routeId, List<RouteStop.Input> stops) {
        session.execute("DELETE FROM route_stops WHERE route_id = $1", routeId);
        int stopOrder = 1;
        for (RouteStop.Input stop : stops) {
            session.execute(
                    """
                    INSERT INTO route_stops (route_id, stop_order, terminal_id, distance_km, minutes_from_start)
                    VALUES ($1, $2, $3, $4, $5)""",
                    routeId, stopOrder++, stop.terminalId(), stop.distanceKm(), stop.minutesFromStart());
        }
    }

    public void delete(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "routes", "route", id, deletedBy, now);
    }

    public boolean hasFaresOrTrips(SqlSession session, UUID id) {
        return session.findExactlyOne(
                row -> row.flag("found"),
                """
                SELECT EXISTS (SELECT 1 FROM fares WHERE route_id = $1)
                    OR EXISTS (SELECT 1 FROM trips WHERE route_id = $1) AS found""",
                id);
    }

    public boolean hasUnfinishedTrips(SqlSession session, UUID id) {
        return session.findOne(
                row -> true,
                """
                SELECT id FROM trips
                WHERE route_id = $1 AND status IN ('scheduled', 'boarding', 'departed')
                LIMIT 1""",
                id).isPresent();
    }

    public List<Fare> findFares(SqlSession session, UUID routeId) {
        return session.findAll(
                RouteRepository::mapFare,
                "SELECT " + FARE_COLUMNS + FARE_FROM + """
                WHERE fares.route_id = $1
                ORDER BY bus_types.name, fares.from_stop, fares.to_stop, fares.valid_during DESC""",
                routeId);
    }

    public Optional<Fare> findFare(SqlSession session, UUID id) {
        return session.findOne(
                RouteRepository::mapFare, "SELECT " + FARE_COLUMNS + FARE_FROM + "WHERE fares.id = $1", id);
    }

    /** The price of a journey for a departure on {@code date}. */
    public Optional<Long> findPrice(
            SqlSession session, UUID routeId, UUID busTypeId, int fromStop, int toStop, LocalDate date) {
        return session.findOne(
                row -> row.number("price"),
                """
                SELECT price FROM fares
                WHERE route_id = $1 AND bus_type_id = $2 AND from_stop = $3 AND to_stop = $4 AND valid_during @> $5::date""",
                routeId, busTypeId, fromStop, toStop, date);
    }

    public UUID insertFare(SqlSession session, UUID routeId, Fare.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO fares (
                    route_id, bus_type_id, from_stop, to_stop, price, valid_during
                    , created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, $3, $4, $5, daterange($6, $7, '[]'), $8, $9, $8, $9)
                RETURNING id""",
                routeId, input.busTypeId(), input.fromStop(), input.toStop(), input.price(), input.validFrom(),
                input.validUntil(), createdBy, now);
    }

    /** Returns false when there is no such fare, or it starts after {@code validUntil}. */
    public boolean endFare(SqlSession session, UUID id, LocalDate validUntil, UUID updatedBy, Instant now) {
        return session.execute(
                """
                UPDATE fares SET
                    valid_during = daterange(lower(valid_during), $1::date, '[]'), updated_by = $2, updated_at = $3
                WHERE id = $4 AND lower(valid_during) <= $1""",
                validUntil, updatedBy, now, id) == 1;
    }

    /** Tickets keep the price they were sold for, so a fare can go. */
    public boolean deleteFare(SqlSession session, UUID id) {
        return session.execute("DELETE FROM fares WHERE id = $1", id) == 1;
    }

    private static Route map(ResultRow row, List<RouteStop> stops) {
        return new Route(
                row.uuid("id"),
                row.text("code"),
                row.text("name"),
                stops,
                row.time("created_at"),
                row.time("updated_at"));
    }

    private static Fare mapFare(ResultRow row) {
        return new Fare(
                row.uuid("id"),
                row.uuid("route_id"),
                row.uuid("bus_type_id"),
                row.text("bus_type_name"),
                row.integer("from_stop"),
                row.integer("to_stop"),
                row.number("price"),
                row.date("valid_from"),
                row.date("valid_until"),
                row.time("created_at"),
                row.time("updated_at"));
    }
}
