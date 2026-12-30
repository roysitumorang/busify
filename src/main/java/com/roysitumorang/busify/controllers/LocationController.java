package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.models.City;
import com.roysitumorang.busify.models.Province;
import com.roysitumorang.busify.models.Terminal;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.sanitizers.LocationSanitizer;
import com.roysitumorang.busify.services.LocationService;

/** Provinces, cities and terminals: read by everyone signed in, changed by an owner. */
public final class LocationController implements Controller {
    private final LocationService locationService;

    public LocationController(LocationService locationService) {
        this.locationService = locationService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/provinces", Access.SIGNED_IN, this::indexProvinces)
                .post("/v1/provinces", Access.OWNER, this::createProvince)
                .get("/v1/provinces/{id}", Access.SIGNED_IN, this::showProvince)
                .put("/v1/provinces/{id}", Access.OWNER, this::updateProvince)
                .delete("/v1/provinces/{id}", Access.OWNER, this::deleteProvince)
                .get("/v1/cities", Access.SIGNED_IN, this::indexCities)
                .post("/v1/cities", Access.OWNER, this::createCity)
                .get("/v1/cities/{id}", Access.SIGNED_IN, this::showCity)
                .put("/v1/cities/{id}", Access.OWNER, this::updateCity)
                .delete("/v1/cities/{id}", Access.OWNER, this::deleteCity)
                .get("/v1/terminals", Access.SIGNED_IN, this::indexTerminals)
                .post("/v1/terminals", Access.OWNER, this::createTerminal)
                .get("/v1/terminals/{id}", Access.SIGNED_IN, this::showTerminal)
                .put("/v1/terminals/{id}", Access.OWNER, this::updateTerminal)
                .delete("/v1/terminals/{id}", Access.OWNER, this::deleteTerminal);
    }

    private Response indexProvinces(Request request) {
        return Response.ok(locationService.findProvinces(request.query("q"), request.page()));
    }

    private Response createProvince(Request request) {
        Province.Input input = LocationSanitizer.province(request.body());
        return Response.created("province created", locationService.createProvince(input, request.currentUser().id()));
    }

    private Response showProvince(Request request) {
        return Response.ok(locationService.findProvince(request.pathId("province")));
    }

    private Response updateProvince(Request request) {
        Province.Input input = LocationSanitizer.province(request.body());
        return Response.ok(
                "province updated",
                locationService.updateProvince(request.pathId("province"), input, request.currentUser().id()));
    }

    private Response deleteProvince(Request request) {
        locationService.deleteProvince(request.pathId("province"), request.currentUser().id());
        return Response.noContent();
    }

    private Response indexCities(Request request) {
        City.Filter filter = new City.Filter(request.query("q"), request.queryUuid("province_id"));
        return Response.ok(locationService.findCities(filter, request.page()));
    }

    private Response createCity(Request request) {
        City.Input input = LocationSanitizer.city(request.body());
        return Response.created("city created", locationService.createCity(input, request.currentUser().id()));
    }

    private Response showCity(Request request) {
        return Response.ok(locationService.findCity(request.pathId("city")));
    }

    private Response updateCity(Request request) {
        City.Input input = LocationSanitizer.city(request.body());
        return Response.ok(
                "city updated", locationService.updateCity(request.pathId("city"), input, request.currentUser().id()));
    }

    private Response deleteCity(Request request) {
        locationService.deleteCity(request.pathId("city"), request.currentUser().id());
        return Response.noContent();
    }

    private Response indexTerminals(Request request) {
        Terminal.Filter filter = new Terminal.Filter(request.query("q"), request.queryUuid("city_id"));
        return Response.ok(locationService.findTerminals(filter, request.page()));
    }

    private Response createTerminal(Request request) {
        Terminal.Input input = LocationSanitizer.terminal(request.body());
        return Response.created("terminal created", locationService.createTerminal(input, request.currentUser().id()));
    }

    private Response showTerminal(Request request) {
        return Response.ok(locationService.findTerminal(request.pathId("terminal")));
    }

    private Response updateTerminal(Request request) {
        Terminal.Input input = LocationSanitizer.terminal(request.body());
        return Response.ok(
                "terminal updated",
                locationService.updateTerminal(request.pathId("terminal"), input, request.currentUser().id()));
    }

    private Response deleteTerminal(Request request) {
        locationService.deleteTerminal(request.pathId("terminal"), request.currentUser().id());
        return Response.noContent();
    }
}
