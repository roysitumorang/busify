package com.roysitumorang.busify.models;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** {@code endsOn} is the last day, null for a permanent contract. */
public record EmploymentContract(
        UUID id,
        UUID employeeId,
        Type contractType,
        LocalDate startsOn,
        LocalDate endsOn,
        long baseSalary,
        Instant createdAt,
        Instant updatedAt) {

    public enum Type implements TextValue { PERMANENT, FIXED_TERM }

    public record Input(Type contractType, LocalDate startsOn, LocalDate endsOn, long baseSalary) {
    }
}
