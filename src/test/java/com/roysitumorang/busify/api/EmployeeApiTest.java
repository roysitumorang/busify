package com.roysitumorang.busify.api;

import com.roysitumorang.busify.models.Role;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** docs/specs/05-employees.md, through the API. */
class EmployeeApiTest extends CompanyApiTest {
    @Test
    @DisplayName("HR-01: an employee number and a national id number belong to one employee")
    void numbersAreUnique() {
        String position = createPosition("office");
        Map<String, Object> employee = employee(position);
        post(owner, "/v1/employees", employee).expect(201);
        post(owner, "/v1/employees", with(employee(position), "employee_number", employee.get("employee_number")))
                .expect(422, "an employee with this number");
        post(owner, "/v1/employees", with(employee(position), "national_id_number", employee.get("national_id_number")))
                .expect(422, "national id number");
        post(owner, "/v1/employees", with(employee(position), "national_id_number", "123")).expect(400, "16 digits");
    }

    @Test
    @DisplayName("HR-02: a position in use keeps its job type")
    void positionKeepsItsJob() {
        String position = createPosition("driver");
        String employee = post(owner, "/v1/employees", employee(position)).expect(201).id();
        put(owner, "/v1/positions/" + position, body("name", "Senior driver " + next(), "job_type", "driver")).expect(200);
        put(owner, "/v1/positions/" + position, body("name", "Office", "job_type", "office")).expect(422);
        delete(owner, "/v1/positions/" + position).expect(422, "still has employees");
        delete(owner, "/v1/employees/" + employee).expect(204);
        delete(owner, "/v1/positions/" + position).expect(204);
    }

    @Test
    @DisplayName("HR-03: one contract at a time")
    void contractsDontOverlap() {
        String path = "/v1/employees/" + createEmployee("office") + "/contracts";
        post(owner, path, body("contract_type", "fixed_term", "starts_on", "2027-01-01", "ends_on", "2027-06-30",
                "base_salary", 5_000_000)).expect(201);
        Map<String, Object> permanent = body(
                "contract_type", "permanent", "starts_on", "2027-06-30", "base_salary", 6_000_000);
        post(owner, path, permanent).expect(422, "already has a contract in that period");
        String id = post(owner, path, with(permanent, "starts_on", "2027-07-01")).expect(201).id();
        assertTrue(get(owner, path).data().get(0).get("ends_on").isNull());
        put(owner, "/v1/contracts/" + id + "/end", body("ends_on", "2027-06-01")).expect(422);
        assertEquals("2027-12-31",
                put(owner, "/v1/contracts/" + id + "/end", body("ends_on", "2027-12-31")).expect(200)
                        .get("ends_on").asText());
    }

    @Test
    @DisplayName("HR-04: the last working day ends the contract, and waits for planned leaves")
    void leavingTheCompany() {
        Map<String, Object> body = employee(createPosition("office"));
        String id = post(owner, "/v1/employees", body).expect(201).id();
        post(owner, "/v1/employees/" + id + "/contracts", body(
                "contract_type", "permanent", "starts_on", "2026-01-01", "base_salary", 5_000_000)).expect(201);
        String leave = post(owner, "/v1/employees/" + id + "/leaves", body(
                "leave_type", "annual", "starts_on", "2027-07-05", "ends_on", "2027-07-06", "reason", "family"))
                .expect(201).id();
        post(owner, "/v1/leaves/" + leave + "/approve", null).expect(200);
        put(owner, "/v1/employees/" + id, with(body, "left_on", "2027-06-30")).expect(422, "a trip or a leave after");
        post(owner, "/v1/leaves/" + leave + "/cancel", null).expect(200);
        put(owner, "/v1/employees/" + id, with(body, "left_on", "2027-06-30")).expect(200);
        assertEquals("2027-06-30",
                get(owner, "/v1/employees/" + id + "/contracts").data().get(0).get("ends_on").asText());
    }

    @Test
    @DisplayName("HR-06: ticketing and mechanics see only names to assign, nothing private")
    void optionsHideWhatIsPrivate() {
        String driver = createDriver();
        String ticketing = signInAs(Role.TICKETING, null);
        get(ticketing, "/v1/employees/" + driver).expect(403);
        Answer options = get(ticketing, "/v1/employees/options?job_type=driver").expect(200);
        assertTrue(options.raw().contains(driver));
        assertFalse(options.raw().contains("national_id_number"));
        get(ticketing, "/v1/employees/options").expect(400, "job_type: is required");
    }

    @Test
    @DisplayName("NTF-01: a licence that expires soon is reported to HR")
    void expiringLicencesAreReported() {
        String driver = createEmployee("driver");
        addLicence(driver, "b2_umum", TODAY.plusDays(10));
        String name = get(owner, "/v1/employees/" + driver).get("full_name").asText();
        TestServer.APPLICATION.remind();
        assertTrue(get(signInAs(Role.HR, null), "/v1/notifications?limit=100").raw()
                .contains("Driving licence B2 UMUM of " + name + " expires on 2027-06-12"));
    }
}
