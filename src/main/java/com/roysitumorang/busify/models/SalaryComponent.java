package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.UUID;

/** An allowance or a deduction of one employee. */
public record SalaryComponent(
        UUID id,
        UUID employeeId,
        String name,
        Kind kind,
        Calculation calculation,
        long amount,
        Instant createdAt,
        Instant updatedAt) {

    public enum Kind implements TextValue { ALLOWANCE, DEDUCTION }

    /** Once a month, for each day attended, or for each trip finished as crew. */
    public enum Calculation implements TextValue { MONTHLY, PER_DAY, PER_TRIP }

    public record Input(String name, Kind kind, Calculation calculation, long amount) {
    }
}
