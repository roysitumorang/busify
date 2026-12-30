package com.roysitumorang.busify.api;

import com.roysitumorang.busify.models.Role;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** docs/specs/07-attendance-and-leaves.md, through the API. */
class AttendanceApiTest extends CompanyApiTest {
    private String hr;

    @BeforeAll
    void createMasterData() {
        hr = signInAs(Role.HR, null);
    }

    private String createShift(String startsAt, String endsAt) {
        return post(hr, "/v1/shifts", body(
                "name", "Shift " + next(), "starts_at", startsAt, "ends_at", endsAt, "late_tolerance_minutes", 10))
                .expect(201).id();
    }

    private Answer plan(String employeeId, String shiftId, String... dates) {
        return post(hr, "/v1/attendances", body(
                "employee_id", employeeId, "shift_id", shiftId, "work_dates", List.of(dates)));
    }

    @Test
    @DisplayName("ATT-01: one shift a day, only while employed, all dates or none")
    void roster() {
        String employee = createEmployee("office");
        String shift = createShift("08:00", "17:00");
        plan(employee, shift, "2027-06-03", "2027-06-04").expect(201);
        plan(employee, shift, "2027-06-05", "2027-06-04").expect(422, "already has a shift on that date");
        plan(employee, shift, "2025-06-05").expect(422, "isn't employed on 2025-06-05");
        assertEquals(2, get(hr, "/v1/attendances?employee_id=" + employee).get("total").asInt());
        String id = get(hr, "/v1/attendances?employee_id=" + employee).rows().get(0).get("id").asText();
        delete(hr, "/v1/attendances/" + id).expect(204);
        delete(hr, "/v1/attendances/" + id).expect(422);
    }

    @Test
    @DisplayName("ATT-02, ATT-04: lateness counts from the start of the shift, and HR corrects a mistake")
    void clocking() {
        String employee = createEmployee("office");
        String me = signInAs(Role.DRIVER, employee);
        post(me, "/v1/attendances/clock_in", null).expect(422, "you have no shift today");
        plan(employee, createShift("08:00", "17:00"), "2027-06-02").expect(201);
        CLOCK.set(Instant.parse("2027-06-02T01:15:00Z"));
        post(me, "/v1/attendances/clock_out", null).expect(422, "you haven't clocked in");
        Answer in = post(me, "/v1/attendances/clock_in", null).expect(200);
        assertEquals(15, in.get("late_minutes").asInt());
        post(me, "/v1/attendances/clock_in", null).expect(422, "you already clocked in");
        CLOCK.set(Instant.parse("2027-06-02T10:00:00Z"));
        assertEquals(525, post(me, "/v1/attendances/clock_out", null).expect(200).get("worked_minutes").asInt());
        delete(hr, "/v1/attendances/" + in.id()).expect(422, "clocked in already");
        put(me, "/v1/attendances/" + in.id(), body("clock_in_at", "2027-06-02T08:00:00+07:00")).expect(403);
        Answer corrected = put(hr, "/v1/attendances/" + in.id(), body(
                "clock_in_at", "2027-06-02T08:05:00+07:00", "clock_out_at", "2027-06-02T17:05:00+07:00")).expect(200);
        assertEquals(0, corrected.get("late_minutes").asInt());
        assertEquals(540, corrected.get("worked_minutes").asInt());
        CLOCK.set(TestServer.START);
    }

    @Test
    @DisplayName("ATT-03: a night shift ends the next day")
    void nightShift() {
        String employee = createEmployee("office");
        String me = signInAs(Role.DRIVER, employee);
        plan(employee, createShift("22:00", "06:00"), "2027-06-02").expect(201);
        CLOCK.set(Instant.parse("2027-06-02T15:00:00Z"));
        post(me, "/v1/attendances/clock_in", null).expect(200);
        CLOCK.set(Instant.parse("2027-06-02T23:00:00Z"));
        Answer out = post(me, "/v1/attendances/clock_out", null).expect(200);
        assertEquals(480, out.get("worked_minutes").asInt());
        assertEquals("2027-06-02", out.get("work_date").asText());
        CLOCK.set(TestServer.START);
    }

    @Test
    @DisplayName("LEV-01: annual leave has a quota per year")
    void quota() {
        String employee = createEmployee("office");
        String path = "/v1/employees/" + employee + "/leaves";
        Map<String, Object> leave = body(
                "leave_type", "annual", "starts_on", "2027-06-07", "ends_on", "2027-06-16", "reason", "holiday");
        String first = post(hr, path, leave).expect(201).id();
        String second = post(hr, path, with(leave, "starts_on", "2027-08-02", "ends_on", "2027-08-04")).expect(201).id();
        post(hr, "/v1/leaves/" + first + "/approve", null).expect(200);
        post(hr, "/v1/leaves/" + second + "/approve", null).expect(422, "only 2 days of annual leave are left in 2027");
        post(hr, path, with(leave, "leave_type", "sick", "starts_on", "2027-08-02", "ends_on", "2027-08-31")).expect(201);
        post(hr, path, with(leave, "starts_on", "2027-12-31", "ends_on", "2028-01-01")).expect(400, "same year");
    }

    @Test
    @DisplayName("LEV-03, LEV-04, LEV-05: who decides on a leave, and who cancels it")
    void decisions() {
        String employee = createEmployee("office");
        String me = signInAs(Role.HR, employee);
        Map<String, Object> leave = body(
                "leave_type", "unpaid", "starts_on", "2027-06-21", "ends_on", "2027-06-22", "reason", "moving house");
        String id = post(me, "/v1/leaves/mine", leave).expect(201).id();
        post(me, "/v1/leaves/" + id + "/approve", null).expect(422, "your own leave");
        post(hr, "/v1/leaves/" + id + "/reject", null).expect(200);
        post(hr, "/v1/leaves/" + id + "/approve", null).expect(422, "rejected can't become approved");

        String driver = signInAs(Role.DRIVER, createEmployee("driver"));
        String own = post(driver, "/v1/leaves/mine", leave).expect(201).id();
        post(signInAs(Role.DRIVER, createEmployee("driver")), "/v1/leaves/" + own + "/cancel", null).expect(404);
        post(hr, "/v1/leaves/" + own + "/approve", null).expect(200);
        post(driver, "/v1/leaves/" + own + "/cancel", null).expect(422, "only HR can cancel");
        post(hr, "/v1/leaves/" + own + "/cancel", null).expect(200);
        assertEquals("cancelled", get(driver, "/v1/leaves/mine").rows().get(0).get("status").asText());
        get(owner, "/v1/leaves/mine").expect(422, "isn't linked to an employee");
    }
}
