package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.models.Fare;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Route;
import com.roysitumorang.busify.models.RouteStop;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.RouteRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Routes with their stops, and fares. Rules: docs/specs/08-routes-and-fares.md. */
public final class RouteService {
    private final Database database;
    private final RouteRepository routeRepository;
    private final LocationService locationService;
    private final BusTypeService busTypeService;
    private final CompanyClock clock;

    public RouteService(
            Database database,
            RouteRepository routeRepository,
            LocationService locationService,
            BusTypeService busTypeService,
            CompanyClock clock) {
        this.database = database;
        this.routeRepository = routeRepository;
        this.locationService = locationService;
        this.busTypeService = busTypeService;
        this.clock = clock;
    }

    public Page<Route> findRoutes(String keyword, PageRequest page) {
        return routeRepository.findRoutes(database, keyword, page);
    }

    public Route findRoute(UUID id) {
        return routeRepository.findRoute(database, id, false)
                .orElseThrow(() -> ApplicationException.notFound("route"));
    }

    public Route create(Route.Input input, UUID createdBy) {
        requireTerminals(input);
        UUID id = database.inTransaction(transaction -> {
            UUID routeId = routeRepository.insert(transaction, input, createdBy, clock.now());
            routeRepository.replaceStops(transaction, routeId, input.stops());
            return routeId;
        });
        return findRoute(id);
    }

    public Route update(UUID id, Route.Input input, UUID updatedBy) {
        Route route = findRoute(id);
        requireTerminals(input);
        database.inTransaction(transaction -> {
            routeRepository.update(transaction, id, input, updatedBy, clock.now());
            if (!route.hasSameStops(input.stops())) {
                // RTE-02: fares and tickets name the stops by their order
                if (routeRepository.hasFaresOrTrips(transaction, id)) {
                    throw ApplicationException.ruleBroken(
                            "the stops can't change once the route has fares or trips, make a new route instead");
                }
                routeRepository.replaceStops(transaction, id, input.stops());
            }
            return null;
        });
        return findRoute(id);
    }

    private void requireTerminals(Route.Input input) {
        for (RouteStop.Input stop : input.stops()) {
            locationService.findTerminal(stop.terminalId());
        }
    }

    public void delete(UUID id, UUID deletedBy) {
        // RTE-03
        if (routeRepository.hasUnfinishedTrips(database, id)) {
            throw ApplicationException.ruleBroken("the route still has trips to finish");
        }
        routeRepository.delete(database, id, deletedBy, clock.now());
    }

    public List<Fare> findFares(UUID routeId) {
        findRoute(routeId);
        return routeRepository.findFares(database, routeId);
    }

    /** RTE-04: PostgreSQL refuses two prices for the same journey on the same day. */
    public Fare createFare(UUID routeId, Fare.Input input, UUID createdBy) {
        findRoute(routeId).stop(input.toStop());
        busTypeService.findBusType(input.busTypeId());
        return findFare(routeRepository.insertFare(database, routeId, input, createdBy, clock.now()));
    }

    public Fare endFare(UUID id, LocalDate validUntil, UUID updatedBy) {
        Fare fare = findFare(id);
        if (!routeRepository.endFare(database, id, validUntil, updatedBy, clock.now())) {
            throw ApplicationException.ruleBroken("the fare starts on " + fare.validFrom() + ", after that date");
        }
        return findFare(id);
    }

    public void deleteFare(UUID id) {
        if (!routeRepository.deleteFare(database, id)) {
            throw ApplicationException.notFound("fare");
        }
    }

    private Fare findFare(UUID id) {
        return routeRepository.findFare(database, id).orElseThrow(() -> ApplicationException.notFound("fare"));
    }
}
