package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.models.CurrentUser;
import com.roysitumorang.busify.models.EmploymentContract;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Payroll;
import com.roysitumorang.busify.models.Payslip;
import com.roysitumorang.busify.models.SalaryComponent;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.EmployeeRepository;
import com.roysitumorang.busify.repositories.PayrollRepository;
import com.roysitumorang.busify.repositories.SqlSession;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** The monthly payroll. Rules: docs/specs/06-payroll.md; the arithmetic is in {@link PayrollCalculator}. */
public final class PayrollService {
    private static final int OWN_PAYSLIPS = 24;

    private final Database database;
    private final PayrollRepository payrollRepository;
    private final EmployeeRepository employeeRepository;
    private final CompanyClock clock;

    public PayrollService(
            Database database,
            PayrollRepository payrollRepository,
            EmployeeRepository employeeRepository,
            CompanyClock clock) {
        this.database = database;
        this.payrollRepository = payrollRepository;
        this.employeeRepository = employeeRepository;
        this.clock = clock;
    }

    public Page<Payroll> findPayrolls(PageRequest page) {
        return payrollRepository.findPayrolls(database, page);
    }

    public Payroll findPayroll(UUID id) {
        return payrollRepository.findPayroll(database, id).orElseThrow(() -> ApplicationException.notFound("payroll"));
    }

    public Page<Payslip> findPayslips(UUID payrollId, PageRequest page) {
        findPayroll(payrollId);
        return payrollRepository.findPayslips(database, payrollId, page);
    }

    public List<Payslip> findOwnPayslips(CurrentUser currentUser) {
        return payrollRepository.findPayslipsOfEmployee(database, currentUser.requireEmployeeId(), OWN_PAYSLIPS);
    }

    public Payroll create(YearMonth month, UUID createdBy) {
        // PAY-06
        if (month.isAfter(YearMonth.from(clock.today()))) {
            throw ApplicationException.ruleBroken("the month hasn't started yet");
        }
        UUID id = database.inTransaction(transaction -> {
            UUID payrollId = payrollRepository.insert(transaction, month.atDay(1), createdBy, clock.now());
            writePayslips(transaction, payrollId, month, createdBy);
            return payrollId;
        });
        return findPayroll(id);
    }

    /** PAY-05: after a correction of an attendance, a contract or a component. */
    public Payroll recalculate(UUID id, UUID updatedBy) {
        database.inTransaction(transaction -> {
            Payroll payroll = lock(transaction, id, Payroll.Status.DRAFT);
            payrollRepository.deletePayslips(transaction, id);
            writePayslips(transaction, id, YearMonth.from(payroll.period()), updatedBy);
            return null;
        });
        return findPayroll(id);
    }

    public Payroll approve(UUID id, UUID approvedBy) {
        database.inTransaction(transaction -> {
            lock(transaction, id, Payroll.Status.DRAFT);
            payrollRepository.approve(transaction, id, approvedBy, clock.now());
            return null;
        });
        return findPayroll(id);
    }

    public Payroll markPaid(UUID id, UUID updatedBy) {
        database.inTransaction(transaction -> {
            lock(transaction, id, Payroll.Status.APPROVED);
            payrollRepository.markPaid(transaction, id, updatedBy, clock.now());
            return null;
        });
        return findPayroll(id);
    }

    public void delete(UUID id) {
        database.inTransaction(transaction -> {
            lock(transaction, id, Payroll.Status.DRAFT);
            payrollRepository.delete(transaction, id);
            return null;
        });
    }

    private Payroll lock(SqlSession transaction, UUID id, Payroll.Status expected) {
        Payroll payroll = payrollRepository.lockPayroll(transaction, id)
                .orElseThrow(() -> ApplicationException.notFound("payroll"));
        if (payroll.status() != expected) {
            throw ApplicationException.ruleBroken("the payroll is already " + payroll.status().value());
        }
        return payroll;
    }

    /** One payslip per employee with a contract in the month. Each table is read once, for all employees together. */
    private void writePayslips(SqlSession transaction, UUID payrollId, YearMonth month, UUID writtenBy) {
        LocalDate first = month.atDay(1);
        LocalDate last = month.atEndOfMonth();
        Map<UUID, Integer> attendedDays = payrollRepository.countAttendedDays(transaction, first, last);
        Map<UUID, Integer> trips = payrollRepository.countTrips(
                transaction, clock.startOf(first), clock.startOf(last.plusDays(1)));
        Map<UUID, Integer> unpaidLeaveDays = payrollRepository.countUnpaidLeaveDays(transaction, first, last);
        Map<UUID, List<SalaryComponent>> components = employeeRepository.findAllComponents(transaction).stream()
                .collect(Collectors.groupingBy(SalaryComponent::employeeId));
        Map<UUID, List<EmploymentContract>> contracts =
                employeeRepository.findContractsDuring(transaction, first, last).stream()
                        .collect(Collectors.groupingBy(EmploymentContract::employeeId));

        long totalNetPay = 0;
        for (Map.Entry<UUID, List<EmploymentContract>> entry : contracts.entrySet()) {
            UUID employeeId = entry.getKey();
            PayrollCalculator.Input input = new PayrollCalculator.Input(
                    employeeId,
                    month.lengthOfMonth(),
                    entry.getValue().stream()
                            .map(contract -> new PayrollCalculator.ContractDays(
                                    daysInside(contract, first, last), contract.baseSalary()))
                            .toList(),
                    attendedDays.getOrDefault(employeeId, 0),
                    trips.getOrDefault(employeeId, 0),
                    unpaidLeaveDays.getOrDefault(employeeId, 0),
                    components.getOrDefault(employeeId, List.of()));
            PayrollCalculator.Result result = PayrollCalculator.calculate(input);
            payrollRepository.insertPayslip(transaction, payrollId, input, result, clock.now());
            totalNetPay += result.netPay();
        }
        payrollRepository.updateTotals(
                transaction, payrollId, contracts.size(), totalNetPay, writtenBy, clock.now());
    }

    static int daysInside(EmploymentContract contract, LocalDate first, LocalDate last) {
        LocalDate from = contract.startsOn().isAfter(first) ? contract.startsOn() : first;
        LocalDate until = contract.endsOn() != null && contract.endsOn().isBefore(last) ? contract.endsOn() : last;
        return Math.toIntExact(ChronoUnit.DAYS.between(from, until)) + 1;
    }
}
