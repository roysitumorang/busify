package com.roysitumorang.busify.models;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

public record Leave(
        UUID id,
        UUID employeeId,
        String employeeName,
        Type leaveType,
        LocalDate startsOn,
        LocalDate endsOn,
        int dayCount,
        String reason,
        Status status,
        UUID decidedBy,
        Instant decidedAt,
        Instant createdAt,
        Instant updatedAt) {

    public enum Type implements TextValue { ANNUAL, SICK, UNPAID }

    /** LEV-03: pending → approved, rejected or cancelled; approved → cancelled. */
    public enum Status implements TextValue {
        PENDING, APPROVED, REJECTED, CANCELLED;

        public boolean canBecome(Status next) {
            return switch (this) {
                case PENDING -> next != PENDING;
                case APPROVED -> next == CANCELLED;
                case REJECTED, CANCELLED -> false;
            };
        }
    }

    public record Input(Type leaveType, LocalDate startsOn, LocalDate endsOn, String reason) {
        public int dayCount() {
            return Math.toIntExact(ChronoUnit.DAYS.between(startsOn, endsOn)) + 1;
        }
    }

    public record Filter(UUID employeeId, Status status) {
    }

    /** LEV-01: whether {@code requested} more days still fit in the year's annual leave. */
    public static boolean fitsQuota(int usedDays, int requestedDays, int annualLeaveDays) {
        return usedDays + requestedDays <= annualLeaveDays;
    }
}
