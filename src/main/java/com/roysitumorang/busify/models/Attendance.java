package com.roysitumorang.busify.models;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** One employee's day: the shift planned by HR, then the times of clocking in and out. */
public record Attendance(
        UUID id,
        UUID employeeId,
        String employeeName,
        UUID shiftId,
        String shiftName,
        LocalTime startsAt,
        LocalTime endsAt,
        int lateToleranceMinutes,
        LocalDate workDate,
        Instant clockInAt,
        Instant clockOutAt,
        int lateMinutes,
        int workedMinutes,
        Instant createdAt,
        Instant updatedAt) {

    /** The roster: one shift for several days. */
    public record RosterInput(UUID employeeId, UUID shiftId, List<LocalDate> workDates) {
    }

    /** HR's correction of a forgotten or wrong clocking. */
    public record Correction(Instant clockInAt, Instant clockOutAt) {
    }

    public record Filter(UUID employeeId, LocalDate from, LocalDate until) {
    }
}
