package com.roysitumorang.busify.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.roysitumorang.busify.models.Role;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** docs/specs/06-payroll.md, through the API. */
class PayrollApiTest extends CompanyApiTest {
    @Test
    @DisplayName("PAY-01 to PAY-06: from the attendance to the paid payslip")
    void payrollOfAMonth() {
        CLOCK.set(TestServer.START);
        String employee = createEmployee("office");
        String hr = signInAs(Role.HR, null);
        String me = signInAs(Role.DRIVER, employee);
        // 11 May to 31 May: 21 of 31 days
        post(hr, "/v1/employees/" + employee + "/contracts", body(
                "contract_type", "permanent", "starts_on", "2027-05-11", "base_salary", 6_200_000)).expect(201);
        String components = "/v1/employees/" + employee + "/salary_components";
        post(hr, components, body("name", "Meals", "kind", "allowance", "calculation", "per_day", "amount", 25_000))
                .expect(201);
        String loan = post(hr, components, body(
                "name", "Loan", "kind", "deduction", "calculation", "monthly", "amount", 200_000)).expect(201).id();
        String shift = post(hr, "/v1/shifts", body("name", "Shift " + next(), "starts_at", "08:00", "ends_at", "17:00",
                "late_tolerance_minutes", 0)).expect(201).id();
        Answer roster = post(hr, "/v1/attendances", body(
                "employee_id", employee, "shift_id", shift, "work_dates", List.of("2027-05-12", "2027-05-13")))
                .expect(201);
        put(hr, "/v1/attendances/" + roster.data().get(0).get("id").asText(), body(
                "clock_in_at", "2027-05-12T08:00:00+07:00", "clock_out_at", "2027-05-12T17:00:00+07:00")).expect(200);
        String leave = post(hr, "/v1/employees/" + employee + "/leaves", body(
                "leave_type", "unpaid", "starts_on", "2027-05-31", "ends_on", "2027-06-01", "reason", "family"))
                .expect(201).id();
        post(hr, "/v1/leaves/" + leave + "/approve", null).expect(200);

        post(hr, "/v1/payrolls", body("year", 2027, "month", 7)).expect(422, "hasn't started");
        String payroll = post(hr, "/v1/payrolls", body("year", 2027, "month", 5)).expect(201).id();
        post(hr, "/v1/payrolls", body("year", 2027, "month", 5)).expect(422, "already exists");
        JsonNode payslip = findPayslip(hr, payroll, employee);
        // 6,200,000 × 21 / 31 = 4,200,000 and 1 day of meals; less 1 of 21 days unpaid and the loan
        assertEquals(4_225_000, payslip.get("gross_pay").asLong());
        assertEquals(400_000, payslip.get("total_deductions").asLong());
        assertEquals(3_825_000, payslip.get("net_pay").asLong());
        assertEquals(4, payslip.get("lines").size());

        assertEquals(0, get(me, "/v1/payslips/mine").expect(200).data().size());
        post(hr, "/v1/payrolls/" + payroll + "/pay", null).expect(422, "already draft");
        delete(hr, "/v1/salary_components/" + loan).expect(204);
        post(hr, "/v1/payrolls/" + payroll + "/recalculate", null).expect(200);
        assertEquals(4_025_000, findPayslip(hr, payroll, employee).get("net_pay").asLong());

        post(hr, "/v1/payrolls/" + payroll + "/approve", null).expect(403);
        post(owner, "/v1/payrolls/" + payroll + "/approve", null).expect(200);
        post(hr, "/v1/payrolls/" + payroll + "/recalculate", null).expect(422, "already approved");
        delete(hr, "/v1/payrolls/" + payroll).expect(422, "already approved");
        assertEquals(1, get(me, "/v1/payslips/mine").expect(200).data().size());
        assertEquals("paid", post(hr, "/v1/payrolls/" + payroll + "/pay", null).expect(200).get("status").asText());
    }

    private static JsonNode findPayslip(String token, String payrollId, String employeeId) {
        for (JsonNode row : get(token, "/v1/payrolls/" + payrollId + "/payslips?limit=100").expect(200).rows()) {
            if (row.get("employee_id").asText().equals(employeeId)) {
                return row;
            }
        }
        throw new AssertionError("no payslip of " + employeeId);
    }
}
