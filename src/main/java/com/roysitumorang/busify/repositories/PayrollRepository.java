package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.helper.Json;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Payroll;
import com.roysitumorang.busify.models.Payslip;
import com.roysitumorang.busify.services.PayrollCalculator;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Tables payrolls and payslips, and the counts a payroll needs from attendances, trips and leaves. */
public final class PayrollRepository {
    private static final String COLUMNS = """
            payrolls.id, payrolls.period, payrolls.status, payrolls.employee_count, payrolls.total_net_pay
            , payrolls.approved_by, payrolls.approved_at, payrolls.paid_at, payrolls.created_at
            , payrolls.updated_at""";
    private static final PageQuery PAGE = new PageQuery("payrolls", COLUMNS, "", "payrolls.period DESC, payrolls.id");
    private static final String PAYSLIP_COLUMNS = """
            payslips.id, payslips.payroll_id, payrolls.period, payslips.employee_id
            , employees.full_name AS employee_name, payslips.attended_days, payslips.trip_count
            , payslips.unpaid_leave_days, payslips.gross_pay, payslips.total_deductions, payslips.net_pay
            , payslips.lines::text AS lines, payslips.created_at""";
    private static final String PAYSLIP_JOINS = """
            JOIN payrolls ON payrolls.id = payslips.payroll_id
            JOIN employees ON employees.id = payslips.employee_id""";
    private static final PageQuery PAYSLIP_PAGE =
            new PageQuery("payslips", PAYSLIP_COLUMNS, PAYSLIP_JOINS, "payslips.id");

    public Page<Payroll> findPayrolls(SqlSession session, PageRequest page) {
        return PAGE.find(session, new SqlConditions(), page, PayrollRepository::map);
    }

    public Optional<Payroll> findPayroll(SqlSession session, UUID id) {
        return session.findOne(PayrollRepository::map, "SELECT " + COLUMNS + " FROM payrolls WHERE id = $1", id);
    }

    public Optional<Payroll> lockPayroll(SqlSession session, UUID id) {
        return session.findOne(
                PayrollRepository::map, "SELECT " + COLUMNS + " FROM payrolls WHERE id = $1 FOR UPDATE", id);
    }

    public UUID insert(SqlSession session, LocalDate period, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO payrolls (period, status, created_by, created_at, updated_by, updated_at)
                VALUES ($1, 'draft', $2, $3, $2, $3)
                RETURNING id""",
                period, createdBy, now);
    }

    public void updateTotals(
            SqlSession session, UUID id, int employeeCount, long totalNetPay, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE payrolls SET employee_count = $1, total_net_pay = $2, updated_by = $3, updated_at = $4
                WHERE id = $5""",
                employeeCount, totalNetPay, updatedBy, now, id);
    }

    public void approve(SqlSession session, UUID id, UUID approvedBy, Instant now) {
        session.execute(
                """
                UPDATE payrolls SET
                    status = 'approved', approved_by = $1, approved_at = $2, updated_by = $1, updated_at = $2
                WHERE id = $3""",
                approvedBy, now, id);
    }

    public void markPaid(SqlSession session, UUID id, UUID updatedBy, Instant now) {
        session.execute(
                "UPDATE payrolls SET status = 'paid', paid_at = $1, updated_by = $2, updated_at = $1 WHERE id = $3",
                now, updatedBy, id);
    }

    /** Its payslips go with it (ON DELETE CASCADE). */
    public void delete(SqlSession session, UUID id) {
        session.execute("DELETE FROM payrolls WHERE id = $1", id);
    }

    public void deletePayslips(SqlSession session, UUID payrollId) {
        session.execute("DELETE FROM payslips WHERE payroll_id = $1", payrollId);
    }

    public void insertPayslip(
            SqlSession session, UUID payrollId, PayrollCalculator.Input input, PayrollCalculator.Result result, Instant now) {
        session.execute(
                """
                INSERT INTO payslips (
                    payroll_id, employee_id, attended_days, trip_count, unpaid_leave_days, gross_pay, total_deductions
                    , lines, created_at
                ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8::text::jsonb, $9)""",
                payrollId, input.employeeId(), input.attendedDays(), input.tripCount(), input.unpaidLeaveDays(),
                result.grossPay(), result.totalDeductions(), Json.toText(result.lines()), now);
    }

    public Page<Payslip> findPayslips(SqlSession session, UUID payrollId, PageRequest page) {
        SqlConditions conditions = new SqlConditions().add("payslips.payroll_id = ?", payrollId);
        return PAYSLIP_PAGE.find(session, conditions, page, PayrollRepository::mapPayslip);
    }

    /** The payslips an employee may see: those of approved and paid payrolls. */
    public List<Payslip> findPayslipsOfEmployee(SqlSession session, UUID employeeId, int limit) {
        return session.findAll(
                PayrollRepository::mapPayslip,
                "SELECT " + PAYSLIP_COLUMNS + " FROM payslips " + PAYSLIP_JOINS + """
                 WHERE payslips.employee_id = $1 AND payrolls.status IN ('approved', 'paid')
                ORDER BY payrolls.period DESC
                LIMIT $2""",
                employeeId, limit);
    }

    /** Days clocked in per employee, from {@code from} to {@code until}. */
    public Map<UUID, Integer> countAttendedDays(SqlSession session, LocalDate from, LocalDate until) {
        return counts(
                session,
                """
                SELECT employee_id, count(*) AS total
                FROM attendances
                WHERE work_date BETWEEN $1 AND $2 AND clock_in_at IS NOT NULL
                GROUP BY employee_id""",
                from, until);
    }

    /** Trips finished as crew per employee, by arrival time. */
    public Map<UUID, Integer> countTrips(SqlSession session, Instant from, Instant until) {
        return counts(
                session,
                """
                SELECT trip_crews.employee_id, count(*) AS total
                FROM trip_crews
                JOIN trips ON trips.id = trip_crews.trip_id
                WHERE trips.status = 'arrived' AND trips.arrived_at >= $1 AND trips.arrived_at < $2
                GROUP BY trip_crews.employee_id""",
                from, until);
    }

    /** Approved unpaid leave days per employee, only the days inside the period. */
    public Map<UUID, Integer> countUnpaidLeaveDays(SqlSession session, LocalDate from, LocalDate until) {
        return counts(
                session,
                """
                SELECT employee_id, sum(least(ends_on, $2) - greatest(starts_on, $1) + 1) AS total
                FROM leaves
                WHERE leave_type = 'unpaid' AND status = 'approved' AND starts_on <= $2 AND ends_on >= $1
                GROUP BY employee_id""",
                from, until);
    }

    private static Map<UUID, Integer> counts(SqlSession session, String sql, Object... parameters) {
        Map<UUID, Integer> counts = new HashMap<>();
        session.findAll(
                row -> counts.put(row.uuid("employee_id"), Math.toIntExact(row.number("total"))), sql, parameters);
        return counts;
    }

    private static Payroll map(ResultRow row) {
        return new Payroll(
                row.uuid("id"),
                row.date("period"),
                row.choice("status", Payroll.Status.class),
                row.integer("employee_count"),
                row.number("total_net_pay"),
                row.uuid("approved_by"),
                row.time("approved_at"),
                row.time("paid_at"),
                row.time("created_at"),
                row.time("updated_at"));
    }

    private static Payslip mapPayslip(ResultRow row) {
        return new Payslip(
                row.uuid("id"),
                row.uuid("payroll_id"),
                row.date("period"),
                row.uuid("employee_id"),
                row.text("employee_name"),
                row.integer("attended_days"),
                row.integer("trip_count"),
                row.integer("unpaid_leave_days"),
                row.number("gross_pay"),
                row.number("total_deductions"),
                row.number("net_pay"),
                List.of(Json.fromText(row.text("lines"), Payslip.Line[].class)),
                row.time("created_at"));
    }
}
