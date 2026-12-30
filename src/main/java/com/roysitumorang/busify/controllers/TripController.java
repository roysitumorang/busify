package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.Trip;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.sanitizers.MaintenanceSanitizer;
import com.roysitumorang.busify.sanitizers.TripSanitizer;
import com.roysitumorang.busify.services.BookingService;
import com.roysitumorang.busify.services.TripService;
import java.util.UUID;

/** Trips, from planning to arrival. */
public final class TripController implements Controller {
    private static final Access STAFF = Access.only(Role.TICKETING);
    private static final Access CREW = Access.only(Role.TICKETING, Role.DRIVER);

    private final TripService tripService;
    private final BookingService bookingService;

    public TripController(TripService tripService, BookingService bookingService) {
        this.tripService = tripService;
        this.bookingService = bookingService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/trips", STAFF, this::index)
                .post("/v1/trips", STAFF, this::create)
                .get("/v1/trips/search", STAFF, this::search)
                .get("/v1/trips/mine", Access.SIGNED_IN, this::indexMine)
                .get("/v1/trips/{id}", CREW, this::show)
                .put("/v1/trips/{id}/assignment", STAFF, this::reassign)
                .get("/v1/trips/{id}/seats", STAFF, this::indexSeats)
                .get("/v1/trips/{id}/manifest", CREW, this::showManifest)
                .post("/v1/trips/{id}/board", CREW, this::startBoarding)
                .post("/v1/trips/{id}/depart", CREW, this::depart)
                .post("/v1/trips/{id}/arrive", CREW, this::arrive)
                .post("/v1/trips/{id}/cancel", STAFF, this::cancel);
    }

    private Response index(Request request) {
        Trip.Filter filter = new Trip.Filter(
                request.queryDate("date"),
                request.queryUuid("route_id"),
                request.queryUuid("bus_id"),
                request.queryChoice("status", Trip.Status.class),
                null);
        return Response.ok(tripService.findTrips(filter, request.page()));
    }

    private Response indexMine(Request request) {
        Trip.Filter filter = new Trip.Filter(
                request.queryDate("date"),
                null,
                null,
                request.queryChoice("status", Trip.Status.class),
                request.currentUser().requireEmployeeId());
        return Response.ok(tripService.findTrips(filter, request.page()));
    }

    private Response search(Request request) {
        return Response.ok(tripService.findOffers(
                request.required("from_city_id", request.queryUuid("from_city_id")),
                request.required("to_city_id", request.queryUuid("to_city_id")),
                request.required("date", request.queryDate("date"))));
    }

    private Response create(Request request) {
        Trip.Input input = TripSanitizer.trip(request.body());
        return Response.created("trip created", tripService.create(input, request.currentUser().id()));
    }

    private Response show(Request request) {
        UUID id = request.pathId("trip");
        tripService.requireInCrew(id, request.currentUser());
        return Response.ok(tripService.findTrip(id));
    }

    private Response reassign(Request request) {
        Trip.Assignment assignment = TripSanitizer.assignment(request.body());
        return Response.ok(
                "trip reassigned",
                tripService.reassign(request.pathId("trip"), assignment, request.currentUser().id()));
    }

    private Response indexSeats(Request request) {
        return Response.ok(bookingService.findSeats(
                request.pathId("trip"),
                request.required("from_stop", request.queryInteger("from_stop")),
                request.required("to_stop", request.queryInteger("to_stop"))));
    }

    private Response showManifest(Request request) {
        UUID id = request.pathId("trip");
        tripService.requireInCrew(id, request.currentUser());
        return Response.ok(bookingService.findManifest(id));
    }

    private Response startBoarding(Request request) {
        UUID id = request.pathId("trip");
        tripService.requireInCrew(id, request.currentUser());
        return Response.ok("boarding started", tripService.startBoarding(id, request.currentUser().id()));
    }

    private Response depart(Request request) {
        UUID id = request.pathId("trip");
        tripService.requireInCrew(id, request.currentUser());
        return Response.ok("trip departed", tripService.depart(id, request.currentUser().id()));
    }

    private Response arrive(Request request) {
        UUID id = request.pathId("trip");
        tripService.requireInCrew(id, request.currentUser());
        return Response.ok("trip arrived", tripService.arrive(id, request.currentUser().id()));
    }

    private Response cancel(Request request) {
        String reason = MaintenanceSanitizer.reason(request.body());
        return Response.ok(
                "trip cancelled", tripService.cancel(request.pathId("trip"), reason, request.currentUser().id()));
    }
}
