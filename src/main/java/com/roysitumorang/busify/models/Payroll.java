package com.roysitumorang.busify.models;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** The salaries of one month; {@code period} is its first day. */
public record Payroll(
        UUID id,
        LocalDate period,
        Status status,
        int employeeCount,
        long totalNetPay,
        UUID approvedBy,
        Instant approvedAt,
        Instant paidAt,
        Instant createdAt,
        Instant updatedAt) {

    /** PAY-05: draft (can be calculated again) → approved (fixed) → paid. */
    public enum Status implements TextValue { DRAFT, APPROVED, PAID }
}
