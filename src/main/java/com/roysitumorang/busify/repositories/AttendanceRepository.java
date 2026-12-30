package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.Attendance;
import com.roysitumorang.busify.models.Leave;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Shift;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Tables shifts, attendances and leaves. */
public final class AttendanceRepository {
    private static final String SHIFT_COLUMNS =
            "id, name, starts_at, ends_at, late_tolerance_minutes, created_at, updated_at";
    private static final String COLUMNS = """
            attendances.id, attendances.employee_id, employees.full_name AS employee_name, attendances.shift_id
            , shifts.name AS shift_name, shifts.starts_at, shifts.ends_at, shifts.late_tolerance_minutes
            , attendances.work_date, attendances.clock_in_at, attendances.clock_out_at, attendances.late_minutes
            , attendances.worked_minutes, attendances.created_at, attendances.updated_at""";
    private static final String JOINS = """
            JOIN employees ON employees.id = attendances.employee_id
            JOIN shifts ON shifts.id = attendances.shift_id""";
    private static final PageQuery PAGE =
            new PageQuery("attendances", COLUMNS, JOINS, "attendances.work_date DESC, attendances.id DESC");
    private static final String LEAVE_COLUMNS = """
            leaves.id, leaves.employee_id, employees.full_name AS employee_name, leaves.leave_type, leaves.starts_on
            , leaves.ends_on, leaves.day_count, leaves.reason, leaves.status, leaves.decided_by, leaves.decided_at
            , leaves.created_at, leaves.updated_at""";
    private static final String LEAVE_JOINS = "JOIN employees ON employees.id = leaves.employee_id";
    private static final PageQuery LEAVE_PAGE = new PageQuery("leaves", LEAVE_COLUMNS, LEAVE_JOINS, "leaves.id DESC");

    // shifts

    public List<Shift> findShifts(SqlSession session) {
        return session.findAll(
                AttendanceRepository::mapShift,
                "SELECT " + SHIFT_COLUMNS + " FROM shifts WHERE deleted_at IS NULL ORDER BY starts_at, id");
    }

    public Optional<Shift> findShift(SqlSession session, UUID id) {
        return session.findOne(
                AttendanceRepository::mapShift,
                "SELECT " + SHIFT_COLUMNS + " FROM shifts WHERE id = $1 AND deleted_at IS NULL",
                id);
    }

    public Shift insertShift(SqlSession session, Shift.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                AttendanceRepository::mapShift,
                """
                INSERT INTO shifts (
                    name, starts_at, ends_at, late_tolerance_minutes, created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, $3, $4, $5, $6, $5, $6)
                RETURNING """ + " " + SHIFT_COLUMNS,
                input.name(), input.startsAt(), input.endsAt(), input.lateToleranceMinutes(), createdBy, now);
    }

    public Optional<Shift> updateShift(SqlSession session, UUID id, Shift.Input input, UUID updatedBy, Instant now) {
        return session.findOne(
                AttendanceRepository::mapShift,
                """
                UPDATE shifts SET
                    name = $1, starts_at = $2, ends_at = $3, late_tolerance_minutes = $4, updated_by = $5, updated_at = $6
                WHERE id = $7 AND deleted_at IS NULL
                RETURNING """ + " " + SHIFT_COLUMNS,
                input.name(), input.startsAt(), input.endsAt(), input.lateToleranceMinutes(), updatedBy, now, id);
    }

    public void deleteShift(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "shifts", "shift", id, deletedBy, now);
    }

    // attendances

    public Page<Attendance> findAttendances(SqlSession session, Attendance.Filter filter, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .addIfPresent("attendances.employee_id = ?", filter.employeeId())
                .addIfPresent("attendances.work_date >= ?", filter.from())
                .addIfPresent("attendances.work_date <= ?", filter.until());
        return PAGE.find(session, conditions, page, AttendanceRepository::map);
    }

    public Optional<Attendance> findAttendance(SqlSession session, UUID id) {
        return findOne(session, "attendances.id = $1", id);
    }

    public Optional<Attendance> findOfDate(SqlSession session, UUID employeeId, LocalDate workDate) {
        return findOne(session, "attendances.employee_id = $1 AND attendances.work_date = $2", employeeId, workDate);
    }

    /** The attendance that was clocked in and not out yet. */
    public Optional<Attendance> findOpen(SqlSession session, UUID employeeId) {
        return findOne(
                session,
                """
                attendances.employee_id = $1 AND attendances.clock_in_at IS NOT NULL AND attendances.clock_out_at IS NULL
                ORDER BY attendances.work_date DESC LIMIT 1""",
                employeeId);
    }

    private static Optional<Attendance> findOne(SqlSession session, String condition, Object... parameters) {
        return session.findOne(
                AttendanceRepository::map,
                "SELECT " + COLUMNS + " FROM attendances " + JOINS + " WHERE " + condition,
                parameters);
    }

    public void insertRoster(
            SqlSession session, UUID employeeId, UUID shiftId, LocalDate workDate, UUID createdBy, Instant now) {
        session.execute(
                """
                INSERT INTO attendances (employee_id, shift_id, work_date, created_by, created_at, updated_by, updated_at)
                VALUES ($1, $2, $3, $4, $5, $4, $5)""",
                employeeId, shiftId, workDate, createdBy, now);
    }

    public void updateClock(
            SqlSession session,
            UUID id,
            Instant clockInAt,
            Instant clockOutAt,
            int lateMinutes,
            int workedMinutes,
            UUID updatedBy,
            Instant now) {
        session.execute(
                """
                UPDATE attendances SET
                    clock_in_at = $1, clock_out_at = $2, late_minutes = $3, worked_minutes = $4
                    , updated_by = $5, updated_at = $6
                WHERE id = $7""",
                clockInAt, clockOutAt, lateMinutes, workedMinutes, updatedBy, now, id);
    }

    /** Takes a day off the roster. Returns false when it isn't there, or was clocked in already. */
    public boolean deleteUnused(SqlSession session, UUID id) {
        return session.execute("DELETE FROM attendances WHERE id = $1 AND clock_in_at IS NULL", id) == 1;
    }

    // leaves

    public Page<Leave> findLeaves(SqlSession session, Leave.Filter filter, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .addIfPresent("leaves.employee_id = ?", filter.employeeId())
                .addIfPresent("leaves.status = ?", filter.status());
        return LEAVE_PAGE.find(session, conditions, page, AttendanceRepository::mapLeave);
    }

    public Optional<Leave> findLeave(SqlSession session, UUID id) {
        return session.findOne(
                AttendanceRepository::mapLeave,
                "SELECT " + LEAVE_COLUMNS + " FROM leaves " + LEAVE_JOINS + " WHERE leaves.id = $1",
                id);
    }

    public Optional<Leave> lockLeave(SqlSession session, UUID id) {
        return session.findOne(
                AttendanceRepository::mapLeave,
                "SELECT " + LEAVE_COLUMNS + " FROM leaves " + LEAVE_JOINS + " WHERE leaves.id = $1 FOR UPDATE OF leaves",
                id);
    }

    public UUID insertLeave(SqlSession session, UUID employeeId, Leave.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO leaves (
                    employee_id, leave_type, starts_on, ends_on, reason, status
                    , created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, $3, $4, $5, 'pending', $6, $7, $6, $7)
                RETURNING id""",
                employeeId, input.leaveType(), input.startsOn(), input.endsOn(), input.reason(), createdBy, now);
    }

    public void updateLeaveStatus(SqlSession session, UUID id, Leave.Status status, UUID decidedBy, Instant now) {
        session.execute(
                """
                UPDATE leaves SET status = $1, decided_by = $2, decided_at = $3, updated_by = $2, updated_at = $3
                WHERE id = $4""",
                status, decidedBy, now, id);
    }

    /** The approved annual leave days of a calendar year. */
    public int countAnnualLeaveDays(SqlSession session, UUID employeeId, int year) {
        return session.findExactlyOne(
                row -> Math.toIntExact(row.number("days")),
                """
                SELECT coalesce(sum(day_count), 0)::bigint AS days
                FROM leaves
                WHERE employee_id = $1 AND leave_type = 'annual' AND status = 'approved'
                    AND starts_on BETWEEN $2 AND $3""",
                employeeId, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
    }

    private static Shift mapShift(ResultRow row) {
        return new Shift(
                row.uuid("id"),
                row.text("name"),
                row.timeOfDay("starts_at"),
                row.timeOfDay("ends_at"),
                row.integer("late_tolerance_minutes"),
                row.time("created_at"),
                row.time("updated_at"));
    }

    private static Attendance map(ResultRow row) {
        return new Attendance(
                row.uuid("id"),
                row.uuid("employee_id"),
                row.text("employee_name"),
                row.uuid("shift_id"),
                row.text("shift_name"),
                row.timeOfDay("starts_at"),
                row.timeOfDay("ends_at"),
                row.integer("late_tolerance_minutes"),
                row.date("work_date"),
                row.time("clock_in_at"),
                row.time("clock_out_at"),
                row.integer("late_minutes"),
                row.integer("worked_minutes"),
                row.time("created_at"),
                row.time("updated_at"));
    }

    private static Leave mapLeave(ResultRow row) {
        return new Leave(
                row.uuid("id"),
                row.uuid("employee_id"),
                row.text("employee_name"),
                row.choice("leave_type", Leave.Type.class),
                row.date("starts_on"),
                row.date("ends_on"),
                row.integer("day_count"),
                row.text("reason"),
                row.choice("status", Leave.Status.class),
                row.uuid("decided_by"),
                row.time("decided_at"),
                row.time("created_at"),
                row.time("updated_at"));
    }
}
