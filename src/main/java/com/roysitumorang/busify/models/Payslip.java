package com.roysitumorang.busify.models;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record Payslip(
        UUID id,
        UUID payrollId,
        LocalDate period,
        UUID employeeId,
        String employeeName,
        int attendedDays,
        int tripCount,
        int unpaidLeaveDays,
        long grossPay,
        long totalDeductions,
        long netPay,
        List<Line> lines,
        Instant createdAt) {

    /** One amount and how it was reached: quantity × rate. */
    public record Line(String name, SalaryComponent.Kind kind, int quantity, long rate, long amount) {
    }
}
