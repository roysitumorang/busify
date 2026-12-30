package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.models.DrivingLicence;
import com.roysitumorang.busify.models.Employee;
import com.roysitumorang.busify.models.EmploymentContract;
import com.roysitumorang.busify.models.Position;
import com.roysitumorang.busify.models.SalaryComponent;
import com.roysitumorang.busify.router.RequestBody;
import java.time.LocalDate;

/** Reads the bodies of the position, employee, contract, licence and salary component routes. */
public final class EmployeeSanitizer {
    private EmployeeSanitizer() {
    }

    public static Position.Input position(RequestBody body) {
        Position.Input input = new Position.Input(
                body.text("name", 100), body.choice("job_type", Position.JobType.class));
        body.finish();
        return input;
    }

    public static Employee.Input employee(RequestBody body) {
        Employee.Input input = new Employee.Input(
                body.uuid("position_id"),
                body.text("employee_number", 30),
                body.text("full_name", 100),
                body.text("national_id_number", 16),
                body.date("birth_date"),
                body.text("phone", 30),
                body.optionalText("address", 500),
                body.date("joined_on"),
                body.optionalDate("left_on"));
        // HR-01
        body.require(
                input.nationalIdNumber() == null || input.nationalIdNumber().matches("\\d{16}"),
                "national_id_number",
                "must be 16 digits");
        body.require(
                input.birthDate() == null || input.joinedOn() == null
                        || !input.birthDate().plusYears(18).isAfter(input.joinedOn()),
                "birth_date",
                "an employee must be at least 18 on joined_on");
        body.require(
                input.leftOn() == null || input.joinedOn() == null || !input.leftOn().isBefore(input.joinedOn()),
                "left_on",
                "must not be before joined_on");
        body.finish();
        return input;
    }

    public static EmploymentContract.Input contract(RequestBody body) {
        EmploymentContract.Input input = new EmploymentContract.Input(
                body.choice("contract_type", EmploymentContract.Type.class),
                body.date("starts_on"),
                body.optionalDate("ends_on"),
                body.money("base_salary"));
        // HR-03
        boolean isFixedTerm = input.contractType() == EmploymentContract.Type.FIXED_TERM;
        body.require(
                input.contractType() == null || isFixedTerm == (input.endsOn() != null),
                "ends_on",
                isFixedTerm ? "is required for a fixed_term contract" : "must be empty for a permanent contract");
        body.require(
                input.endsOn() == null || input.startsOn() == null || !input.endsOn().isBefore(input.startsOn()),
                "ends_on",
                "must not be before starts_on");
        body.finish();
        return input;
    }

    public static LocalDate contractEnd(RequestBody body) {
        LocalDate endsOn = body.date("ends_on");
        body.finish();
        return endsOn;
    }

    public static DrivingLicence.Input licence(RequestBody body) {
        DrivingLicence.Input input = new DrivingLicence.Input(
                body.choice("licence_class", DrivingLicence.LicenceClass.class),
                body.text("licence_number", 30),
                body.date("expires_on"));
        body.finish();
        return input;
    }

    public static SalaryComponent.Input component(RequestBody body) {
        SalaryComponent.Input input = new SalaryComponent.Input(
                body.text("name", 100),
                body.choice("kind", SalaryComponent.Kind.class),
                body.choice("calculation", SalaryComponent.Calculation.class),
                body.number("amount", 1, 1_000_000_000));
        body.finish();
        return input;
    }
}
