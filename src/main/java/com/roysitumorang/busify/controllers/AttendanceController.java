package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.models.Attendance;
import com.roysitumorang.busify.models.Leave;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.Shift;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.sanitizers.AttendanceSanitizer;
import com.roysitumorang.busify.services.AttendanceService;

/** Shifts, the roster, clocking in and out, and leaves. */
public final class AttendanceController implements Controller {
    private static final Access STAFF = Access.only(Role.HR);

    private final AttendanceService attendanceService;

    public AttendanceController(AttendanceService attendanceService) {
        this.attendanceService = attendanceService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/shifts", Access.SIGNED_IN, this::indexShifts)
                .post("/v1/shifts", STAFF, this::createShift)
                .put("/v1/shifts/{id}", STAFF, this::updateShift)
                .delete("/v1/shifts/{id}", STAFF, this::deleteShift)
                .get("/v1/attendances", STAFF, this::index)
                .post("/v1/attendances", STAFF, this::createRoster)
                .get("/v1/attendances/mine", Access.SIGNED_IN, this::indexMine)
                .post("/v1/attendances/clock_in", Access.SIGNED_IN, this::clockIn)
                .post("/v1/attendances/clock_out", Access.SIGNED_IN, this::clockOut)
                .put("/v1/attendances/{id}", STAFF, this::correct)
                .delete("/v1/attendances/{id}", STAFF, this::deleteFromRoster)
                .get("/v1/leaves", STAFF, this::indexLeaves)
                .get("/v1/leaves/mine", Access.SIGNED_IN, this::indexMyLeaves)
                .post("/v1/leaves/mine", Access.SIGNED_IN, this::requestMyLeave)
                .post("/v1/employees/{id}/leaves", STAFF, this::requestLeave)
                .post("/v1/leaves/{id}/approve", STAFF, this::approveLeave)
                .post("/v1/leaves/{id}/reject", STAFF, this::rejectLeave)
                .post("/v1/leaves/{id}/cancel", Access.SIGNED_IN, this::cancelLeave);
    }

    private Response indexShifts(Request request) {
        return Response.ok(attendanceService.findShifts());
    }

    private Response createShift(Request request) {
        Shift.Input input = AttendanceSanitizer.shift(request.body());
        return Response.created("shift created", attendanceService.createShift(input, request.currentUser().id()));
    }

    private Response updateShift(Request request) {
        Shift.Input input = AttendanceSanitizer.shift(request.body());
        return Response.ok(
                "shift updated",
                attendanceService.updateShift(request.pathId("shift"), input, request.currentUser().id()));
    }

    private Response deleteShift(Request request) {
        attendanceService.deleteShift(request.pathId("shift"), request.currentUser().id());
        return Response.noContent();
    }

    private Response index(Request request) {
        return Response.ok(attendanceService.findAttendances(
                new Attendance.Filter(
                        request.queryUuid("employee_id"), request.queryDate("from"), request.queryDate("until")),
                request.page()));
    }

    private Response createRoster(Request request) {
        Attendance.RosterInput input = AttendanceSanitizer.roster(request.body());
        return Response.created("roster created", attendanceService.createRoster(input, request.currentUser().id()));
    }

    private Response indexMine(Request request) {
        return Response.ok(attendanceService.findAttendances(
                new Attendance.Filter(
                        request.currentUser().requireEmployeeId(), request.queryDate("from"), request.queryDate("until")),
                request.page()));
    }

    private Response clockIn(Request request) {
        return Response.ok("clocked in", attendanceService.clockIn(request.currentUser()));
    }

    private Response clockOut(Request request) {
        return Response.ok("clocked out", attendanceService.clockOut(request.currentUser()));
    }

    private Response correct(Request request) {
        Attendance.Correction correction = AttendanceSanitizer.correction(request.body());
        return Response.ok(
                "attendance corrected",
                attendanceService.correct(request.pathId("attendance"), correction, request.currentUser().id()));
    }

    private Response deleteFromRoster(Request request) {
        attendanceService.deleteFromRoster(request.pathId("attendance"));
        return Response.noContent();
    }

    private Response indexLeaves(Request request) {
        Leave.Filter filter = new Leave.Filter(
                request.queryUuid("employee_id"), request.queryChoice("status", Leave.Status.class));
        return Response.ok(attendanceService.findLeaves(filter, request.page()));
    }

    private Response indexMyLeaves(Request request) {
        Leave.Filter filter = new Leave.Filter(
                request.currentUser().requireEmployeeId(), request.queryChoice("status", Leave.Status.class));
        return Response.ok(attendanceService.findLeaves(filter, request.page()));
    }

    private Response requestMyLeave(Request request) {
        Leave.Input input = AttendanceSanitizer.leave(request.body());
        return Response.created("leave requested", attendanceService.requestLeave(
                request.currentUser().requireEmployeeId(), input, request.currentUser().id()));
    }

    /** HR writes down a leave for an employee, a sick leave for instance. */
    private Response requestLeave(Request request) {
        Leave.Input input = AttendanceSanitizer.leave(request.body());
        return Response.created(
                "leave requested",
                attendanceService.requestLeave(request.pathId("employee"), input, request.currentUser().id()));
    }

    private Response approveLeave(Request request) {
        return Response.ok(
                "leave approved", attendanceService.approveLeave(request.pathId("leave"), request.currentUser()));
    }

    private Response rejectLeave(Request request) {
        return Response.ok(
                "leave rejected", attendanceService.rejectLeave(request.pathId("leave"), request.currentUser()));
    }

    private Response cancelLeave(Request request) {
        return Response.ok(
                "leave cancelled", attendanceService.cancelLeave(request.pathId("leave"), request.currentUser()));
    }
}
