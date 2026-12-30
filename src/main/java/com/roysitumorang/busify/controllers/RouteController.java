package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.models.Fare;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.Route;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.sanitizers.RouteSanitizer;
import com.roysitumorang.busify.services.RouteService;
import java.time.LocalDate;

/** Routes and fares: read by ticketing, changed by an owner. */
public final class RouteController implements Controller {
    private static final Access READERS = Access.only(Role.TICKETING);

    private final RouteService routeService;

    public RouteController(RouteService routeService) {
        this.routeService = routeService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/routes", READERS, this::index)
                .post("/v1/routes", Access.OWNER, this::create)
                .get("/v1/routes/{id}", READERS, this::show)
                .put("/v1/routes/{id}", Access.OWNER, this::update)
                .delete("/v1/routes/{id}", Access.OWNER, this::delete)
                .get("/v1/routes/{id}/fares", READERS, this::indexFares)
                .post("/v1/routes/{id}/fares", Access.OWNER, this::createFare)
                .put("/v1/fares/{id}/end", Access.OWNER, this::endFare)
                .delete("/v1/fares/{id}", Access.OWNER, this::deleteFare);
    }

    private Response index(Request request) {
        return Response.ok(routeService.findRoutes(request.query("q"), request.page()));
    }

    private Response create(Request request) {
        Route.Input input = RouteSanitizer.route(request.body());
        return Response.created("route created", routeService.create(input, request.currentUser().id()));
    }

    private Response show(Request request) {
        return Response.ok(routeService.findRoute(request.pathId("route")));
    }

    private Response update(Request request) {
        Route.Input input = RouteSanitizer.route(request.body());
        return Response.ok(
                "route updated", routeService.update(request.pathId("route"), input, request.currentUser().id()));
    }

    private Response delete(Request request) {
        routeService.delete(request.pathId("route"), request.currentUser().id());
        return Response.noContent();
    }

    private Response indexFares(Request request) {
        return Response.ok(routeService.findFares(request.pathId("route")));
    }

    private Response createFare(Request request) {
        Fare.Input input = RouteSanitizer.fare(request.body());
        return Response.created(
                "fare created", routeService.createFare(request.pathId("route"), input, request.currentUser().id()));
    }

    private Response endFare(Request request) {
        LocalDate validUntil = RouteSanitizer.fareEnd(request.body());
        return Response.ok(
                "fare updated", routeService.endFare(request.pathId("fare"), validUntil, request.currentUser().id()));
    }

    private Response deleteFare(Request request) {
        routeService.deleteFare(request.pathId("fare"));
        return Response.noContent();
    }
}
