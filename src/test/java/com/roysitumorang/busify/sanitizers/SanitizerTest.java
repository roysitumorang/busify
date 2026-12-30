package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.Json;
import com.roysitumorang.busify.models.BusType;
import com.roysitumorang.busify.models.User;
import com.roysitumorang.busify.router.RequestBody;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rules that sanitizers check on their own, one test per feature. */
class SanitizerTest {
    private static RequestBody body(Object... namesAndValues) {
        Map<String, Object> body = new LinkedHashMap<>();
        for (int index = 0; index < namesAndValues.length; index += 2) {
            body.put((String) namesAndValues[index], namesAndValues[index + 1]);
        }
        return RequestBody.parse(Json.toBytes(body));
    }

    private static void refuses(String expected, Runnable reading) {
        String message = assertThrows(ApplicationException.class, reading::run).getMessage();
        assertTrue(message.contains(expected), "expected \"" + expected + "\" in: " + message);
    }

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("USR-06: usernames and passwords")
    void users() {
        User.Input input = UserSanitizer.newUser(body(
                "username", "budi.s", "full_name", "Budi", "role", "hr", "password", base64("rahasia123")));
        assertEquals("rahasia123", input.password());
        refuses("password: must be 8 to 100 characters", () -> UserSanitizer.newUser(body(
                "username", "budi", "full_name", "Budi", "role", "hr", "password", base64("short"))));
        refuses("password: must be base64", () -> UserSanitizer.signIn(body("username", "budi", "password", "%%%")));
        refuses("username: must be 3 to 50 letters", () -> UserSanitizer.existingUser(body(
                "username", "budi s", "full_name", "Budi", "role", "hr")));
        refuses("role: must be one of owner, ticketing, mechanic, hr, driver", () -> UserSanitizer.existingUser(body(
                "username", "budi", "full_name", "Budi", "role", "boss")));
    }

    @Test
    @DisplayName("MST-03: removed seats must be in the seat plan, whatever their case")
    void busTypes() {
        BusType.Input input = BusTypeSanitizer.busType(body(
                "name", "VIP", "row_count", 2, "left_seats", 2, "right_seats", 1, "back_row_seats", 0,
                "removed_seats", List.of("2c", "2C")));
        assertEquals(List.of("2C"), input.seatPlan().removedSeats());
        refuses("not in the seat plan: 2D", () -> BusTypeSanitizer.busType(body(
                "name", "VIP", "row_count", 2, "left_seats", 2, "right_seats", 1, "back_row_seats", 0,
                "removed_seats", List.of("2D"))));
    }

    @Test
    @DisplayName("AST-04: a document can't expire before it is issued")
    void busDocuments() {
        refuses("expires_on: must not be before issued_on", () -> BusSanitizer.document(body(
                "document_type", "kir", "document_number", "1", "issued_on", "2027-01-02", "expires_on", "2027-01-01")));
    }

    @Test
    @DisplayName("MNT-01, MNT-02: a service needs an interval, a work order an end after its start")
    void maintenance() {
        refuses("interval_km: is required, or interval_days, or both", () -> MaintenanceSanitizer.schedule(body(
                "name", "Oil", "last_service_km", 0, "last_service_on", "2027-01-01")));
        refuses("planned_end_at: must be after planned_start_at", () -> MaintenanceSanitizer.plannedTime(body(
                "planned_start_at", "2027-01-01T08:00:00Z", "planned_end_at", "2027-01-01T08:00:00Z")));
    }

    @Test
    @DisplayName("MNT-05: people only write purchases and adjustments; work orders do the rest")
    void sparePartMovements() {
        refuses("must be purchase or adjustment", () -> SparePartSanitizer.movement(body(
                "movement_type", "usage", "quantity", 1, "note", "x")));
        refuses("quantity: must be a whole number from 1", () -> SparePartSanitizer.movement(body(
                "movement_type", "purchase", "quantity", -1, "unit_cost", 5)));
        refuses("quantity: must not be 0", () -> SparePartSanitizer.movement(body(
                "movement_type", "adjustment", "quantity", 0, "note", "x")));
    }

    @Test
    @DisplayName("HR-01, HR-03: employees are adults, and a fixed term has an end")
    void employees() {
        refuses("birth_date: an employee must be at least 18", () -> EmployeeSanitizer.employee(body(
                "position_id", UUID.randomUUID(), "employee_number", "1", "full_name", "Budi",
                "national_id_number", "1234567890123456", "birth_date", "2009-01-02", "phone", "1",
                "joined_on", "2027-01-01")));
        refuses("ends_on: is required for a fixed_term contract", () -> EmployeeSanitizer.contract(body(
                "contract_type", "fixed_term", "starts_on", "2027-01-01", "base_salary", 1)));
        refuses("ends_on: must be empty for a permanent contract", () -> EmployeeSanitizer.contract(body(
                "contract_type", "permanent", "starts_on", "2027-01-01", "ends_on", "2027-02-01", "base_salary", 1)));
    }

    @Test
    @DisplayName("ATT-01, LEV-01: roster dates and leaves")
    void attendance() {
        refuses("work_dates: must be dates", () -> AttendanceSanitizer.roster(body(
                "employee_id", UUID.randomUUID(), "shift_id", UUID.randomUUID(), "work_dates", List.of("tomorrow"))));
        refuses("work_dates: must be 1 to 31 dates", () -> AttendanceSanitizer.roster(body(
                "employee_id", UUID.randomUUID(), "shift_id", UUID.randomUUID(), "work_dates", List.of())));
        refuses("same year", () -> AttendanceSanitizer.leave(body(
                "leave_type", "annual", "starts_on", "2027-12-31", "ends_on", "2028-01-01", "reason", "x")));
    }

    @Test
    @DisplayName("PAY-06: a payroll is for one month")
    void payrolls() {
        assertEquals(YearMonth.of(2027, 5), PayrollSanitizer.month(body("year", 2027, "month", 5)));
        refuses("month: must be a whole number from 1 to 12", () -> PayrollSanitizer.month(body("year", 2027, "month", 13)));
    }

    @Test
    @DisplayName("RTE-01, RTE-04: stops in order, and a fare goes forward")
    void routes() {
        refuses("stops: must start at 0 km", () -> RouteSanitizer.route(body("code", "A", "name", "A", "stops", List.of(
                Map.of("terminal_id", UUID.randomUUID(), "distance_km", 5, "minutes_from_start", 0),
                Map.of("terminal_id", UUID.randomUUID(), "distance_km", 9, "minutes_from_start", 10)))));
        refuses("to_stop: must be after from_stop", () -> RouteSanitizer.fare(body(
                "bus_type_id", UUID.randomUUID(), "from_stop", 2, "to_stop", 2, "price", 1, "valid_from", "2027-01-01")));
    }

    @Test
    @DisplayName("TRP-04: a crew has a driver")
    void trips() {
        refuses("crew: must have a driver", () -> TripSanitizer.assignment(body("bus_id", UUID.randomUUID(), "crew",
                List.of(Map.of("employee_id", UUID.randomUUID(), "duty", "conductor")))));
    }

    @Test
    @DisplayName("BKG-02, BKG-06: one seat per passenger, and a transfer has a reference")
    void bookings() {
        refuses("passengers: must each have their own seat", () -> BookingSanitizer.booking(body(
                "trip_id", UUID.randomUUID(), "from_stop", 1, "to_stop", 2, "contact_name", "Siti",
                "contact_phone", "1", "passengers", List.of(
                        Map.of("seat_number", "1A", "name", "Siti"), Map.of("seat_number", "1a", "name", "Budi")))));
        refuses("reference: is required for a bank_transfer", () -> BookingSanitizer.payment(body(
                "method", "bank_transfer", "amount", 5)));
    }

    @Test
    @DisplayName("MST-05: the refund rules of the settings fit together")
    void settings() {
        refuses("no_refund_hours: must be at most free_cancellation_hours", () -> SettingSanitizer.setting(body(
                "company_name", "Bus", "seat_hold_minutes", 30, "free_cancellation_hours", 2, "no_refund_hours", 3,
                "cancellation_fee_percent", 25, "bus_turnaround_minutes", 60, "reminder_days", 30, "reminder_km", 1000,
                "annual_leave_days", 12)));
    }
}
