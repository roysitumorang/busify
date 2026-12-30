package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.models.DrivingLicence;
import com.roysitumorang.busify.models.Employee;
import com.roysitumorang.busify.models.EmploymentContract;
import com.roysitumorang.busify.models.Position;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.SalaryComponent;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.sanitizers.EmployeeSanitizer;
import com.roysitumorang.busify.services.EmployeeService;
import java.time.LocalDate;

/** Positions and employees, with their contracts, driving licences and salary components. */
public final class EmployeeController implements Controller {
    private static final Access STAFF = Access.only(Role.HR);

    private final EmployeeService employeeService;

    public EmployeeController(EmployeeService employeeService) {
        this.employeeService = employeeService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/positions", STAFF, this::indexPositions)
                .post("/v1/positions", STAFF, this::createPosition)
                .put("/v1/positions/{id}", STAFF, this::updatePosition)
                .delete("/v1/positions/{id}", STAFF, this::deletePosition)
                .get("/v1/employees", STAFF, this::index)
                .post("/v1/employees", STAFF, this::create)
                .get("/v1/employees/options", Access.only(Role.HR, Role.TICKETING, Role.MECHANIC), this::indexOptions)
                .get("/v1/employees/{id}", STAFF, this::show)
                .put("/v1/employees/{id}", STAFF, this::update)
                .delete("/v1/employees/{id}", STAFF, this::delete)
                .get("/v1/employees/{id}/contracts", STAFF, this::indexContracts)
                .post("/v1/employees/{id}/contracts", STAFF, this::createContract)
                .put("/v1/contracts/{id}/end", STAFF, this::endContract)
                .get("/v1/employees/{id}/driving_licences", STAFF, this::indexLicences)
                .post("/v1/employees/{id}/driving_licences", STAFF, this::createLicence)
                .delete("/v1/driving_licences/{id}", STAFF, this::deleteLicence)
                .get("/v1/employees/{id}/salary_components", STAFF, this::indexComponents)
                .post("/v1/employees/{id}/salary_components", STAFF, this::createComponent)
                .delete("/v1/salary_components/{id}", STAFF, this::deleteComponent);
    }

    private Response indexPositions(Request request) {
        return Response.ok(employeeService.findPositions(request.query("q"), request.page()));
    }

    private Response createPosition(Request request) {
        Position.Input input = EmployeeSanitizer.position(request.body());
        return Response.created("position created", employeeService.createPosition(input, request.currentUser().id()));
    }

    private Response updatePosition(Request request) {
        Position.Input input = EmployeeSanitizer.position(request.body());
        return Response.ok(
                "position updated",
                employeeService.updatePosition(request.pathId("position"), input, request.currentUser().id()));
    }

    private Response deletePosition(Request request) {
        employeeService.deletePosition(request.pathId("position"), request.currentUser().id());
        return Response.noContent();
    }

    private Response index(Request request) {
        Employee.Filter filter = new Employee.Filter(request.query("q"), request.queryUuid("position_id"));
        return Response.ok(employeeService.findEmployees(filter, request.page()));
    }

    private Response indexOptions(Request request) {
        Position.JobType jobType = request.required("job_type", request.queryChoice("job_type", Position.JobType.class));
        return Response.ok(employeeService.findOptions(jobType));
    }

    private Response create(Request request) {
        Employee.Input input = EmployeeSanitizer.employee(request.body());
        return Response.created("employee created", employeeService.create(input, request.currentUser().id()));
    }

    private Response show(Request request) {
        return Response.ok(employeeService.findEmployee(request.pathId("employee")));
    }

    private Response update(Request request) {
        Employee.Input input = EmployeeSanitizer.employee(request.body());
        return Response.ok(
                "employee updated",
                employeeService.update(request.pathId("employee"), input, request.currentUser().id()));
    }

    private Response delete(Request request) {
        employeeService.delete(request.pathId("employee"), request.currentUser().id());
        return Response.noContent();
    }

    private Response indexContracts(Request request) {
        return Response.ok(employeeService.findContracts(request.pathId("employee")));
    }

    private Response createContract(Request request) {
        EmploymentContract.Input input = EmployeeSanitizer.contract(request.body());
        return Response.created(
                "contract created",
                employeeService.createContract(request.pathId("employee"), input, request.currentUser().id()));
    }

    private Response endContract(Request request) {
        LocalDate endsOn = EmployeeSanitizer.contractEnd(request.body());
        return Response.ok(
                "contract updated",
                employeeService.endContract(request.pathId("contract"), endsOn, request.currentUser().id()));
    }

    private Response indexLicences(Request request) {
        return Response.ok(employeeService.findLicences(request.pathId("employee")));
    }

    private Response createLicence(Request request) {
        DrivingLicence.Input input = EmployeeSanitizer.licence(request.body());
        return Response.created(
                "driving licence created",
                employeeService.createLicence(request.pathId("employee"), input, request.currentUser().id()));
    }

    private Response deleteLicence(Request request) {
        employeeService.deleteLicence(request.pathId("driving licence"), request.currentUser().id());
        return Response.noContent();
    }

    private Response indexComponents(Request request) {
        return Response.ok(employeeService.findComponents(request.pathId("employee")));
    }

    private Response createComponent(Request request) {
        SalaryComponent.Input input = EmployeeSanitizer.component(request.body());
        return Response.created(
                "salary component created",
                employeeService.createComponent(request.pathId("employee"), input, request.currentUser().id()));
    }

    private Response deleteComponent(Request request) {
        employeeService.deleteComponent(request.pathId("salary component"), request.currentUser().id());
        return Response.noContent();
    }
}
