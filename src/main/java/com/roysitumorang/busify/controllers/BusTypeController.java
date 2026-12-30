package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.models.BusType;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.sanitizers.BusTypeSanitizer;
import com.roysitumorang.busify.services.BusTypeService;

/** Bus types: read by everyone signed in, changed by an owner. */
public final class BusTypeController implements Controller {
    private final BusTypeService busTypeService;

    public BusTypeController(BusTypeService busTypeService) {
        this.busTypeService = busTypeService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/bus_types", Access.SIGNED_IN, this::index)
                .post("/v1/bus_types", Access.OWNER, this::create)
                .get("/v1/bus_types/{id}", Access.SIGNED_IN, this::show)
                .put("/v1/bus_types/{id}", Access.OWNER, this::update)
                .delete("/v1/bus_types/{id}", Access.OWNER, this::delete);
    }

    private Response index(Request request) {
        return Response.ok(busTypeService.findBusTypes(request.query("q"), request.page()));
    }

    private Response create(Request request) {
        BusType.Input input = BusTypeSanitizer.busType(request.body());
        return Response.created("bus type created", busTypeService.create(input, request.currentUser().id()));
    }

    private Response show(Request request) {
        return Response.ok(busTypeService.findBusType(request.pathId("bus type")));
    }

    private Response update(Request request) {
        BusType.Input input = BusTypeSanitizer.busType(request.body());
        return Response.ok(
                "bus type updated",
                busTypeService.update(request.pathId("bus type"), input, request.currentUser().id()));
    }

    private Response delete(Request request) {
        busTypeService.delete(request.pathId("bus type"), request.currentUser().id());
        return Response.noContent();
    }
}
