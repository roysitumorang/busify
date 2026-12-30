package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.ServiceSchedule;
import com.roysitumorang.busify.models.WorkOrder;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.sanitizers.MaintenanceSanitizer;
import com.roysitumorang.busify.services.MaintenanceService;

/** Regular services and work orders. */
public final class MaintenanceController implements Controller {
    private static final Access STAFF = Access.only(Role.MECHANIC);

    private final MaintenanceService maintenanceService;

    public MaintenanceController(MaintenanceService maintenanceService) {
        this.maintenanceService = maintenanceService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/buses/{id}/service_schedules", STAFF, this::indexSchedules)
                .post("/v1/buses/{id}/service_schedules", STAFF, this::createSchedule)
                .get("/v1/service_schedules/due", STAFF, this::indexDueSchedules)
                .put("/v1/service_schedules/{id}", STAFF, this::updateSchedule)
                .delete("/v1/service_schedules/{id}", STAFF, this::deleteSchedule)
                .get("/v1/work_orders", STAFF, this::index)
                .post("/v1/work_orders", STAFF, this::create)
                .get("/v1/work_orders/{id}", STAFF, this::show)
                .put("/v1/work_orders/{id}/planned_time", STAFF, this::reschedule)
                .post("/v1/work_orders/{id}/start", STAFF, this::start)
                .post("/v1/work_orders/{id}/parts", STAFF, this::usePart)
                .post("/v1/work_orders/{id}/complete", STAFF, this::complete)
                .post("/v1/work_orders/{id}/cancel", STAFF, this::cancel);
    }

    private Response indexSchedules(Request request) {
        return Response.ok(maintenanceService.findSchedulesOfBus(request.pathId("bus")));
    }

    private Response createSchedule(Request request) {
        ServiceSchedule.Input input = MaintenanceSanitizer.schedule(request.body());
        return Response.created(
                "service schedule created",
                maintenanceService.createSchedule(request.pathId("bus"), input, request.currentUser().id()));
    }

    private Response indexDueSchedules(Request request) {
        return Response.ok(maintenanceService.findDueSchedules());
    }

    private Response updateSchedule(Request request) {
        ServiceSchedule.Input input = MaintenanceSanitizer.schedule(request.body());
        return Response.ok(
                "service schedule updated",
                maintenanceService.updateSchedule(
                        request.pathId("service schedule"), input, request.currentUser().id()));
    }

    private Response deleteSchedule(Request request) {
        maintenanceService.deleteSchedule(request.pathId("service schedule"), request.currentUser().id());
        return Response.noContent();
    }

    private Response index(Request request) {
        WorkOrder.Filter filter = new WorkOrder.Filter(
                request.queryUuid("bus_id"), request.queryChoice("status", WorkOrder.Status.class));
        return Response.ok(maintenanceService.findWorkOrders(filter, request.page()));
    }

    private Response create(Request request) {
        WorkOrder.Input input = MaintenanceSanitizer.workOrder(request.body());
        return Response.created(
                "work order created", maintenanceService.createWorkOrder(input, request.currentUser().id()));
    }

    private Response show(Request request) {
        return Response.ok(maintenanceService.findWorkOrder(request.pathId("work order")));
    }

    private Response reschedule(Request request) {
        MaintenanceSanitizer.PlannedTime time = MaintenanceSanitizer.plannedTime(request.body());
        return Response.ok("work order rescheduled", maintenanceService.reschedule(
                request.pathId("work order"), time.startAt(), time.endAt(), request.currentUser().id()));
    }

    private Response start(Request request) {
        return Response.ok(
                "work order started",
                maintenanceService.start(request.pathId("work order"), request.currentUser().id()));
    }

    private Response usePart(Request request) {
        MaintenanceSanitizer.PartUsage usage = MaintenanceSanitizer.partUsage(request.body());
        return Response.ok("part used", maintenanceService.usePart(
                request.pathId("work order"), usage.sparePartId(), usage.quantity(), request.currentUser().id()));
    }

    private Response complete(Request request) {
        WorkOrder.Completion completion = MaintenanceSanitizer.completion(request.body());
        return Response.ok(
                "work order completed",
                maintenanceService.complete(request.pathId("work order"), completion, request.currentUser().id()));
    }

    private Response cancel(Request request) {
        String reason = MaintenanceSanitizer.reason(request.body());
        return Response.ok(
                "work order cancelled",
                maintenanceService.cancel(request.pathId("work order"), reason, request.currentUser().id()));
    }
}
