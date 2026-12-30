package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.TextValue;
import java.time.Instant;
import java.util.UUID;

/**
 * Tables bus_schedules and employee_schedules: when a bus or an employee is taken. PostgreSQL's exclusion constraints
 * refuse two entries that overlap, also between requests at the same moment.
 */
public final class CalendarRepository {
    public enum BusPurpose implements TextValue { TRIP, WORK_ORDER }

    public enum EmployeePurpose implements TextValue { TRIP, LEAVE }

    public void takeBus(
            SqlSession session, UUID busId, BusPurpose purpose, UUID recordId, Instant from, Instant until) {
        session.execute(
                "INSERT INTO bus_schedules (bus_id, purpose, record_id, during) VALUES ($1, $2, $3, int8range($4, $5))",
                busId, purpose, recordId, from, until);
    }

    public void moveBus(SqlSession session, UUID recordId, Instant from, Instant until) {
        session.execute("UPDATE bus_schedules SET during = int8range($1, $2) WHERE record_id = $3", from, until, recordId);
    }

    /** Gives back the time after {@code end}: all of it when the entry hadn't started, nothing when it was over. */
    public void endBus(SqlSession session, UUID recordId, Instant end) {
        session.execute("DELETE FROM bus_schedules WHERE record_id = $1 AND lower(during) >= $2", recordId, end);
        session.execute(
                """
                UPDATE bus_schedules SET during = int8range(lower(during), $1)
                WHERE record_id = $2 AND upper(during) > $1""",
                end, recordId);
    }

    public void releaseBus(SqlSession session, UUID recordId) {
        session.execute("DELETE FROM bus_schedules WHERE record_id = $1", recordId);
    }

    public boolean isBusTakenAfter(SqlSession session, UUID busId, Instant time) {
        return session.findOne(
                row -> true,
                "SELECT id FROM bus_schedules WHERE bus_id = $1 AND during && int8range($2, NULL) LIMIT 1",
                busId, time).isPresent();
    }

    public void takeEmployee(
            SqlSession session, UUID employeeId, EmployeePurpose purpose, UUID recordId, Instant from, Instant until) {
        session.execute(
                """
                INSERT INTO employee_schedules (employee_id, purpose, record_id, during)
                VALUES ($1, $2, $3, int8range($4, $5))""",
                employeeId, purpose, recordId, from, until);
    }

    /** Gives back the crew's time after {@code end}. */
    public void endEmployees(SqlSession session, UUID recordId, Instant end) {
        session.execute("DELETE FROM employee_schedules WHERE record_id = $1 AND lower(during) >= $2", recordId, end);
        session.execute(
                """
                UPDATE employee_schedules SET during = int8range(lower(during), $1)
                WHERE record_id = $2 AND upper(during) > $1""",
                end, recordId);
    }

    public void releaseEmployees(SqlSession session, UUID recordId) {
        session.execute("DELETE FROM employee_schedules WHERE record_id = $1", recordId);
    }

    public boolean isEmployeeTakenAfter(SqlSession session, UUID employeeId, Instant time) {
        return session.findOne(
                row -> true,
                "SELECT id FROM employee_schedules WHERE employee_id = $1 AND during && int8range($2, NULL) LIMIT 1",
                employeeId, time).isPresent();
    }
}
