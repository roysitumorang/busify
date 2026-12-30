package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.sanitizers.PayrollSanitizer;
import com.roysitumorang.busify.services.PayrollService;
import java.time.YearMonth;

/** The monthly payroll and its payslips. Approving is for an owner: HR prepares, someone else checks. */
public final class PayrollController implements Controller {
    private static final Access STAFF = Access.only(Role.HR);

    private final PayrollService payrollService;

    public PayrollController(PayrollService payrollService) {
        this.payrollService = payrollService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/payrolls", STAFF, this::index)
                .post("/v1/payrolls", STAFF, this::create)
                .get("/v1/payrolls/{id}", STAFF, this::show)
                .get("/v1/payrolls/{id}/payslips", STAFF, this::indexPayslips)
                .post("/v1/payrolls/{id}/recalculate", STAFF, this::recalculate)
                .post("/v1/payrolls/{id}/approve", Access.OWNER, this::approve)
                .post("/v1/payrolls/{id}/pay", STAFF, this::markPaid)
                .delete("/v1/payrolls/{id}", STAFF, this::delete)
                .get("/v1/payslips/mine", Access.SIGNED_IN, this::indexMine);
    }

    private Response index(Request request) {
        return Response.ok(payrollService.findPayrolls(request.page()));
    }

    private Response create(Request request) {
        YearMonth month = PayrollSanitizer.month(request.body());
        return Response.created("payroll created", payrollService.create(month, request.currentUser().id()));
    }

    private Response show(Request request) {
        return Response.ok(payrollService.findPayroll(request.pathId("payroll")));
    }

    private Response indexPayslips(Request request) {
        return Response.ok(payrollService.findPayslips(request.pathId("payroll"), request.page()));
    }

    private Response recalculate(Request request) {
        return Response.ok(
                "payroll recalculated",
                payrollService.recalculate(request.pathId("payroll"), request.currentUser().id()));
    }

    private Response approve(Request request) {
        return Response.ok(
                "payroll approved", payrollService.approve(request.pathId("payroll"), request.currentUser().id()));
    }

    private Response markPaid(Request request) {
        return Response.ok(
                "payroll paid", payrollService.markPaid(request.pathId("payroll"), request.currentUser().id()));
    }

    private Response delete(Request request) {
        payrollService.delete(request.pathId("payroll"));
        return Response.noContent();
    }

    private Response indexMine(Request request) {
        return Response.ok(payrollService.findOwnPayslips(request.currentUser()));
    }
}
