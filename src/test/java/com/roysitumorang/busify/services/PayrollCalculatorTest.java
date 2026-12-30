package com.roysitumorang.busify.services;

import com.roysitumorang.busify.models.EmploymentContract;
import com.roysitumorang.busify.models.Payslip;
import com.roysitumorang.busify.models.SalaryComponent;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PayrollCalculatorTest {
    private static SalaryComponent component(
            String name, SalaryComponent.Kind kind, SalaryComponent.Calculation calculation, long amount) {
        return new SalaryComponent(null, null, name, kind, calculation, amount, null, null);
    }

    private static PayrollCalculator.Input input(
            List<PayrollCalculator.ContractDays> contracts, int unpaidLeaveDays, SalaryComponent... components) {
        return new PayrollCalculator.Input(
                UUID.randomUUID(), 30, contracts, 20, 4, unpaidLeaveDays, List.of(components));
    }

    @Test
    @DisplayName("PAY-01: the base salary for the days under contract, also with two contracts in the month")
    void basePay() {
        assertEquals(3_000_000, PayrollCalculator.calculate(input(
                List.of(new PayrollCalculator.ContractDays(30, 3_000_000)), 0)).netPay());
        assertEquals(1_000_000 + 4_000_000, PayrollCalculator.calculate(input(
                List.of(
                        new PayrollCalculator.ContractDays(10, 3_000_000),
                        new PayrollCalculator.ContractDays(20, 6_000_000)),
                0)).netPay());
    }

    @Test
    @DisplayName("PAY-02: unpaid leave costs its share of the base salary, at most all of it")
    void unpaidLeave() {
        List<PayrollCalculator.ContractDays> contract = List.of(new PayrollCalculator.ContractDays(30, 3_000_000));
        assertEquals(2_700_000, PayrollCalculator.calculate(input(contract, 3)).netPay());
        assertEquals(0, PayrollCalculator.calculate(input(contract, 31)).netPay());
    }

    @Test
    @DisplayName("PAY-03: components per month, per day attended and per trip")
    void components() {
        PayrollCalculator.Result result = PayrollCalculator.calculate(input(
                List.of(new PayrollCalculator.ContractDays(30, 3_000_000)),
                0,
                component("Housing", SalaryComponent.Kind.ALLOWANCE, SalaryComponent.Calculation.MONTHLY, 500_000),
                component("Meals", SalaryComponent.Kind.ALLOWANCE, SalaryComponent.Calculation.PER_DAY, 25_000),
                component("Trips", SalaryComponent.Kind.ALLOWANCE, SalaryComponent.Calculation.PER_TRIP, 150_000),
                component("Loan", SalaryComponent.Kind.DEDUCTION, SalaryComponent.Calculation.MONTHLY, 200_000)));
        assertEquals(3_000_000 + 500_000 + 20 * 25_000 + 4 * 150_000, result.grossPay());
        assertEquals(200_000, result.totalDeductions());
        assertEquals(5, result.lines().size());
    }

    @Test
    @DisplayName("PAY-04: deductions never take more than there is")
    void deductionsStopAtZero() {
        PayrollCalculator.Result result = PayrollCalculator.calculate(input(
                List.of(new PayrollCalculator.ContractDays(30, 1_000_000)),
                15,
                component("Loan", SalaryComponent.Kind.DEDUCTION, SalaryComponent.Calculation.MONTHLY, 400_000),
                component("Uniform", SalaryComponent.Kind.DEDUCTION, SalaryComponent.Calculation.MONTHLY, 300_000)));
        assertEquals(0, result.netPay());
        assertEquals(List.of(1_000_000L, 500_000L, 400_000L, 100_000L),
                result.lines().stream().map(Payslip.Line::amount).toList());
    }

    @Test
    @DisplayName("PAY-01: the days of a contract inside the month")
    void contractDays() {
        LocalDate first = LocalDate.of(2027, 2, 1);
        LocalDate last = LocalDate.of(2027, 2, 28);
        assertEquals(28, PayrollService.daysInside(contract("2020-01-01", null), first, last));
        assertEquals(14, PayrollService.daysInside(contract("2027-02-15", null), first, last));
        assertEquals(1, PayrollService.daysInside(contract("2020-01-01", "2027-02-01"), first, last));
    }

    private static EmploymentContract contract(String startsOn, String endsOn) {
        return new EmploymentContract(
                null, null, null, LocalDate.parse(startsOn), endsOn == null ? null : LocalDate.parse(endsOn), 0, null, null);
    }
}
