package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.services.ReportService;
import java.time.YearMonth;

/** Sales, occupancy and bus costs. */
public final class ReportController implements Controller {
    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/reports/sales", Access.only(Role.TICKETING), this::showSales)
                .get("/v1/reports/occupancy", Access.only(Role.TICKETING), this::showOccupancy)
                .get("/v1/reports/bus_costs", Access.only(Role.MECHANIC), this::showBusCosts);
    }

    private Response showSales(Request request) {
        return Response.ok(reportService.findSales(
                request.required("from", request.queryDate("from")),
                request.required("until", request.queryDate("until"))));
    }

    private Response showOccupancy(Request request) {
        return Response.ok(reportService.findOccupancy(
                request.required("from", request.queryDate("from")),
                request.required("until", request.queryDate("until"))));
    }

    /** {@code from} and {@code until} are dates in the first and the last month. */
    private Response showBusCosts(Request request) {
        return Response.ok(reportService.findBusCosts(
                YearMonth.from(request.required("from", request.queryDate("from"))),
                YearMonth.from(request.required("until", request.queryDate("until")))));
    }
}
