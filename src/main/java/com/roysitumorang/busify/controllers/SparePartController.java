package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.SparePart;
import com.roysitumorang.busify.models.SparePartMovement;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.sanitizers.SparePartSanitizer;
import com.roysitumorang.busify.services.SparePartService;

/** Spare parts and their stock. */
public final class SparePartController implements Controller {
    private static final Access STAFF = Access.only(Role.MECHANIC);

    private final SparePartService sparePartService;

    public SparePartController(SparePartService sparePartService) {
        this.sparePartService = sparePartService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/spare_parts", STAFF, this::index)
                .post("/v1/spare_parts", STAFF, this::create)
                .get("/v1/spare_parts/{id}", STAFF, this::show)
                .put("/v1/spare_parts/{id}", STAFF, this::update)
                .delete("/v1/spare_parts/{id}", STAFF, this::delete)
                .get("/v1/spare_parts/{id}/movements", STAFF, this::indexMovements)
                .post("/v1/spare_parts/{id}/movements", STAFF, this::createMovement);
    }

    private Response index(Request request) {
        boolean onlyLow = "true".equals(request.query("low"));
        return Response.ok(sparePartService.findSpareParts(request.query("q"), onlyLow, request.page()));
    }

    private Response create(Request request) {
        SparePart.Input input = SparePartSanitizer.sparePart(request.body());
        return Response.created("spare part created", sparePartService.create(input, request.currentUser().id()));
    }

    private Response show(Request request) {
        return Response.ok(sparePartService.findSparePart(request.pathId("spare part")));
    }

    private Response update(Request request) {
        SparePart.Input input = SparePartSanitizer.sparePart(request.body());
        return Response.ok(
                "spare part updated",
                sparePartService.update(request.pathId("spare part"), input, request.currentUser().id()));
    }

    private Response delete(Request request) {
        sparePartService.delete(request.pathId("spare part"), request.currentUser().id());
        return Response.noContent();
    }

    private Response indexMovements(Request request) {
        return Response.ok(sparePartService.findMovements(request.pathId("spare part"), request.page()));
    }

    private Response createMovement(Request request) {
        SparePartMovement.Input input = SparePartSanitizer.movement(request.body());
        return Response.created(
                "stock updated",
                sparePartService.addMovement(request.pathId("spare part"), input, request.currentUser().id()));
    }
}
