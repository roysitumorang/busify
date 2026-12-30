package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.helper.ApplicationException;
import io.vertx.pgclient.PgException;
import java.util.Map;
import java.util.Objects;

/**
 * Turns a broken constraint of the database into a message for the caller. The constraints are the last word on
 * these rules: two requests at the same moment can both pass a check in Java, but not the constraint.
 */
final class ConstraintMessages {
    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final String EXCLUSION_VIOLATION = "23P01";

    private static final Map<String, String> MESSAGES = Map.ofEntries(
            Map.entry("users_username_key", "username is already in use"),
            Map.entry("users_employee_id_key", "this employee already has an account"),
            Map.entry("provinces_name_key", "a province with this name already exists"),
            Map.entry("cities_name_key", "a city with this name already exists in the province"),
            Map.entry("terminals_name_key", "a terminal with this name already exists in the city"),
            Map.entry("bus_types_name_key", "a bus type with this name already exists"),
            Map.entry("buses_registration_number_key", "a bus with this registration number already exists"),
            Map.entry("buses_fleet_number_key", "a bus with this fleet number already exists"),
            Map.entry("buses_chassis_number_key", "a bus with this chassis number already exists"),
            Map.entry("buses_engine_number_key", "a bus with this engine number already exists"),
            Map.entry("bus_schedules_overlap", "the bus has another trip or a work order at that time"),
            Map.entry("service_schedules_name_key", "the bus already has a service schedule with this name"),
            Map.entry("spare_parts_sku_key", "a spare part with this sku already exists"),
            Map.entry("spare_parts_stock_quantity_check", "not enough stock"),
            Map.entry("positions_name_key", "a position with this name already exists"),
            Map.entry("employees_employee_number_key", "an employee with this number already exists"),
            Map.entry("employees_national_id_number_key", "an employee with this national id number already exists"),
            Map.entry("employee_schedules_overlap", "the employee has another trip or a leave at that time"),
            Map.entry("employment_contracts_overlap", "the employee already has a contract in that period"),
            Map.entry("shifts_name_key", "a shift with this name already exists"),
            Map.entry("attendances_work_date_key", "the employee already has a shift on that date"),
            Map.entry("salary_components_name_key", "the employee already has a salary component with this name"),
            Map.entry("payrolls_period_key", "the payroll of this month already exists"),
            Map.entry("routes_code_key", "a route with this code already exists"),
            Map.entry("route_stops_terminal_key", "a route may stop at a terminal only once"),
            Map.entry("fares_overlap", "a fare for this journey already exists in that period"),
            Map.entry("trip_crews_employee_key", "an employee may be in the crew only once"),
            Map.entry("tickets_seat_overlap", "a seat was just taken, please choose another one"),
            Map.entry("payments_kind_key", "the booking is already paid or refunded"));

    private ConstraintMessages() {
    }

    static RuntimeException translate(PgException error) {
        String message = MESSAGES.get(Objects.requireNonNullElse(error.getConstraint(), ""));
        if (message != null) {
            return ApplicationException.ruleBroken(message);
        }
        return switch (error.getSqlState()) {
            case FOREIGN_KEY_VIOLATION -> ApplicationException.ruleBroken("refers to a record that doesn't exist");
            case UNIQUE_VIOLATION, EXCLUSION_VIOLATION -> ApplicationException.ruleBroken("already exists");
            default -> new IllegalStateException("the database refused: " + error.getMessage(), error);
        };
    }
}
