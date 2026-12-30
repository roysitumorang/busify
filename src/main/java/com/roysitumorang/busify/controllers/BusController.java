package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.models.Bus;
import com.roysitumorang.busify.models.BusDocument;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.sanitizers.BusSanitizer;
import com.roysitumorang.busify.services.BusService;
import java.time.LocalDate;

/** Buses, their documents and odometer readings. */
public final class BusController implements Controller {
    private static final Access READERS = Access.only(Role.MECHANIC, Role.TICKETING);
    private static final Access EDITORS = Access.only(Role.MECHANIC);

    private final BusService busService;

    public BusController(BusService busService) {
        this.busService = busService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/buses", READERS, this::index)
                .post("/v1/buses", EDITORS, this::create)
                .get("/v1/buses/{id}", READERS, this::show)
                .put("/v1/buses/{id}", EDITORS, this::update)
                .delete("/v1/buses/{id}", EDITORS, this::delete)
                .get("/v1/buses/{id}/odometer_readings", EDITORS, this::indexReadings)
                .post("/v1/buses/{id}/odometer_readings", EDITORS, this::createReading)
                .get("/v1/buses/{id}/documents", READERS, this::indexDocuments)
                .post("/v1/buses/{id}/documents", EDITORS, this::createDocument)
                .get("/v1/bus_documents", EDITORS, this::indexExpiringDocuments)
                .put("/v1/bus_documents/{id}", EDITORS, this::updateDocument)
                .delete("/v1/bus_documents/{id}", EDITORS, this::deleteDocument);
    }

    private Response index(Request request) {
        Bus.Filter filter = new Bus.Filter(
                request.query("q"), request.queryUuid("bus_type_id"), request.queryChoice("status", Bus.Status.class));
        return Response.ok(busService.findBuses(filter, request.page()));
    }

    private Response create(Request request) {
        Bus.Input input = BusSanitizer.newBus(request.body());
        return Response.created("bus created", busService.create(input, request.currentUser().id()));
    }

    private Response show(Request request) {
        return Response.ok(busService.findBus(request.pathId("bus")));
    }

    private Response update(Request request) {
        Bus.Input input = BusSanitizer.existingBus(request.body());
        return Response.ok("bus updated", busService.update(request.pathId("bus"), input, request.currentUser().id()));
    }

    private Response delete(Request request) {
        busService.delete(request.pathId("bus"), request.currentUser().id());
        return Response.noContent();
    }

    private Response indexReadings(Request request) {
        return Response.ok(busService.findReadings(request.pathId("bus"), request.page()));
    }

    private Response createReading(Request request) {
        int readingKm = BusSanitizer.reading(request.body());
        return Response.created(
                "odometer updated",
                busService.addReading(request.pathId("bus"), readingKm, request.currentUser().id()));
    }

    private Response indexDocuments(Request request) {
        return Response.ok(busService.findDocumentsOfBus(request.pathId("bus")));
    }

    private Response createDocument(Request request) {
        BusDocument.Input input = BusSanitizer.document(request.body());
        return Response.created(
                "bus document created",
                busService.createDocument(request.pathId("bus"), input, request.currentUser().id()));
    }

    /** The documents of active buses that expire on or before {@code expires_until}. */
    private Response indexExpiringDocuments(Request request) {
        LocalDate until = request.required("expires_until", request.queryDate("expires_until"));
        return Response.ok(busService.findExpiringDocuments(until));
    }

    private Response updateDocument(Request request) {
        BusDocument.Input input = BusSanitizer.document(request.body());
        return Response.ok(
                "bus document updated",
                busService.updateDocument(request.pathId("bus document"), input, request.currentUser().id()));
    }

    private Response deleteDocument(Request request) {
        busService.deleteDocument(request.pathId("bus document"), request.currentUser().id());
        return Response.noContent();
    }
}
