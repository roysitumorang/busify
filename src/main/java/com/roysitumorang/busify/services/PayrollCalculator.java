package com.roysitumorang.busify.services;

import com.roysitumorang.busify.models.Money;
import com.roysitumorang.busify.models.Payslip;
import com.roysitumorang.busify.models.SalaryComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Calculates one payslip. It only calculates: {@link PayrollService} reads what it needs and stores the result, so the
 * rules PAY-01 to PAY-04 of docs/specs/06-payroll.md can be read and tested here alone.
 */
public final class PayrollCalculator {
    private PayrollCalculator() {
    }

    /** The part of a contract inside the month. */
    public record ContractDays(int days, long baseSalary) {
    }

    public record Input(
            UUID employeeId,
            int daysInMonth,
            List<ContractDays> contracts,
            int attendedDays,
            int tripCount,
            int unpaidLeaveDays,
            List<SalaryComponent> components) {
    }

    public record Result(List<Payslip.Line> lines, long grossPay, long totalDeductions) {
        public long netPay() {
            return grossPay - totalDeductions;
        }
    }

    public static Result calculate(Input input) {
        List<Payslip.Line> lines = new ArrayList<>();

        // PAY-01: the base salary, for the days under contract
        int contractDays = 0;
        long basePay = 0;
        for (ContractDays contract : input.contracts()) {
            long amount = Money.proportion(contract.baseSalary(), contract.days(), input.daysInMonth());
            lines.add(new Payslip.Line(
                    "Base salary", SalaryComponent.Kind.ALLOWANCE, contract.days(), contract.baseSalary(), amount));
            contractDays += contract.days();
            basePay += amount;
        }

        // PAY-03: the allowances
        long grossPay = basePay;
        for (SalaryComponent component : input.components()) {
            if (component.kind() == SalaryComponent.Kind.ALLOWANCE) {
                Payslip.Line line = toLine(component, input);
                grossPay += line.amount();
                addUnlessZero(lines, line);
            }
        }

        // PAY-02: unpaid leave takes its share of the base salary; PAY-04: nothing is taken that isn't there
        long remaining = grossPay;
        int unpaidDays = Math.min(input.unpaidLeaveDays(), contractDays);
        if (unpaidDays > 0) {
            long amount = Money.proportion(basePay, unpaidDays, contractDays);
            lines.add(new Payslip.Line(
                    "Unpaid leave", SalaryComponent.Kind.DEDUCTION, unpaidDays, amount / unpaidDays, amount));
            remaining -= amount;
        }
        for (SalaryComponent component : input.components()) {
            if (component.kind() == SalaryComponent.Kind.DEDUCTION) {
                Payslip.Line line = toLine(component, input);
                long amount = Math.min(line.amount(), remaining);
                addUnlessZero(
                        lines, new Payslip.Line(line.name(), line.kind(), line.quantity(), line.rate(), amount));
                remaining -= amount;
            }
        }
        return new Result(List.copyOf(lines), grossPay, grossPay - remaining);
    }

    private static Payslip.Line toLine(SalaryComponent component, Input input) {
        int quantity = switch (component.calculation()) {
            case MONTHLY -> 1;
            case PER_DAY -> input.attendedDays();
            case PER_TRIP -> input.tripCount();
        };
        return new Payslip.Line(
                component.name(), component.kind(), quantity, component.amount(),
                Math.multiplyExact(component.amount(), (long) quantity));
    }

    private static void addUnlessZero(List<Payslip.Line> lines, Payslip.Line line) {
        if (line.amount() > 0) {
            lines.add(line);
        }
    }
}
