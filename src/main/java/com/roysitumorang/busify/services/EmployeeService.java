package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.helper.IndonesianText;
import com.roysitumorang.busify.models.DrivingLicence;
import com.roysitumorang.busify.models.Employee;
import com.roysitumorang.busify.models.EmploymentContract;
import com.roysitumorang.busify.models.Notification;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Position;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.SalaryComponent;
import com.roysitumorang.busify.repositories.CalendarRepository;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.EmployeeRepository;
import com.roysitumorang.busify.repositories.SettingRepository;
import com.roysitumorang.busify.repositories.SqlSession;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Positions, employees, contracts, driving licences and salary components. Rules: docs/specs/05-employees.md. */
public final class EmployeeService {
    private final Database database;
    private final EmployeeRepository employeeRepository;
    private final CalendarRepository calendarRepository;
    private final SettingRepository settingRepository;
    private final NotificationService notificationService;
    private final CompanyClock clock;

    public EmployeeService(
            Database database,
            EmployeeRepository employeeRepository,
            CalendarRepository calendarRepository,
            SettingRepository settingRepository,
            NotificationService notificationService,
            CompanyClock clock) {
        this.database = database;
        this.employeeRepository = employeeRepository;
        this.calendarRepository = calendarRepository;
        this.settingRepository = settingRepository;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    public Page<Position> findPositions(String keyword, PageRequest page) {
        return employeeRepository.findPositions(database, keyword, page);
    }

    public Position findPosition(UUID id) {
        return employeeRepository.findPosition(database, id)
                .orElseThrow(() -> ApplicationException.notFound("position"));
    }

    public Position createPosition(Position.Input input, UUID createdBy) {
        return findPosition(employeeRepository.insertPosition(database, input, createdBy, clock.now()));
    }

    public Position updatePosition(UUID id, Position.Input input, UUID updatedBy) {
        Position position = findPosition(id);
        // HR-02: drivers would silently stop being drivers
        if (position.jobType() != input.jobType() && employeeRepository.hasEmployees(database, id)) {
            throw ApplicationException.ruleBroken("the job type can't change while the position has employees");
        }
        employeeRepository.updatePosition(database, id, input, updatedBy, clock.now());
        return findPosition(id);
    }

    public void deletePosition(UUID id, UUID deletedBy) {
        if (employeeRepository.hasEmployees(database, id)) {
            throw ApplicationException.ruleBroken("the position still has employees");
        }
        employeeRepository.deletePosition(database, id, deletedBy, clock.now());
    }

    public Page<Employee> findEmployees(Employee.Filter filter, PageRequest page) {
        return employeeRepository.findEmployees(database, filter, page);
    }

    public List<Employee.Option> findOptions(Position.JobType jobType) {
        return employeeRepository.findOptions(database, jobType, clock.today());
    }

    public Employee findEmployee(UUID id) {
        return employeeRepository.findEmployee(database, id)
                .orElseThrow(() -> ApplicationException.notFound("employee"));
    }

    public Employee create(Employee.Input input, UUID createdBy) {
        findPosition(input.positionId());
        return findEmployee(employeeRepository.insert(database, input, createdBy, clock.now()));
    }

    public Employee update(UUID id, Employee.Input input, UUID updatedBy) {
        Employee employee = findEmployee(id);
        findPosition(input.positionId());
        database.inTransaction(transaction -> {
            if (input.leftOn() != null && !input.leftOn().equals(employee.leftOn())) {
                endEmployment(transaction, id, input.leftOn(), updatedBy);
            }
            employeeRepository.update(transaction, id, input, updatedBy, clock.now());
            return null;
        });
        return findEmployee(id);
    }

    /** HR-04: nobody leaves with trips still on their calendar, and the pay stops with the last working day. */
    private void endEmployment(SqlSession transaction, UUID id, LocalDate lastDay, UUID updatedBy) {
        if (calendarRepository.isEmployeeTakenAfter(transaction, id, clock.startOf(lastDay.plusDays(1)))) {
            throw ApplicationException.ruleBroken("the employee has a trip or a leave after the last working day");
        }
        if (employeeRepository.hasContractAfter(transaction, id, lastDay)) {
            throw ApplicationException.ruleBroken("the employee has a contract that starts after the last working day");
        }
        employeeRepository.endRunningContract(transaction, id, lastDay, updatedBy, clock.now());
    }

    public void delete(UUID id, UUID deletedBy) {
        if (calendarRepository.isEmployeeTakenAfter(database, id, clock.now())) {
            throw ApplicationException.ruleBroken("the employee still has a trip or a leave planned");
        }
        employeeRepository.delete(database, id, deletedBy, clock.now());
    }

    public List<EmploymentContract> findContracts(UUID employeeId) {
        findEmployee(employeeId);
        return employeeRepository.findContracts(database, employeeId);
    }

    /** HR-03: PostgreSQL refuses a contract that overlaps another one of the employee. */
    public EmploymentContract createContract(UUID employeeId, EmploymentContract.Input input, UUID createdBy) {
        findEmployee(employeeId);
        return employeeRepository.insertContract(database, employeeId, input, createdBy, clock.now());
    }

    public EmploymentContract endContract(UUID id, LocalDate endsOn, UUID updatedBy) {
        return employeeRepository.endContract(database, id, endsOn, updatedBy, clock.now())
                .orElseThrow(() -> ApplicationException.ruleBroken(
                        "there is no such contract, or it starts after that date"));
    }

    public List<DrivingLicence> findLicences(UUID employeeId) {
        findEmployee(employeeId);
        return employeeRepository.findLicences(database, employeeId);
    }

    public DrivingLicence createLicence(UUID employeeId, DrivingLicence.Input input, UUID createdBy) {
        findEmployee(employeeId);
        UUID id = employeeRepository.insertLicence(database, employeeId, input, createdBy, clock.now());
        return employeeRepository.findLicence(database, id).orElseThrow();
    }

    public void deleteLicence(UUID id, UUID deletedBy) {
        employeeRepository.deleteLicence(database, id, deletedBy, clock.now());
    }

    public List<SalaryComponent> findComponents(UUID employeeId) {
        findEmployee(employeeId);
        return employeeRepository.findComponents(database, employeeId);
    }

    public SalaryComponent createComponent(UUID employeeId, SalaryComponent.Input input, UUID createdBy) {
        findEmployee(employeeId);
        return employeeRepository.insertComponent(database, employeeId, input, createdBy, clock.now());
    }

    public void deleteComponent(UUID id, UUID deletedBy) {
        employeeRepository.deleteComponent(database, id, deletedBy, clock.now());
    }

    /** NTF-01: runs every day. */
    public void remindExpiringLicences() {
        LocalDate until = clock.today().plusDays(settingRepository.find(database).reminderDays());
        for (DrivingLicence licence : employeeRepository.findExpiringLicences(database, until, clock.today())) {
            String name = "SIM " + licence.licenceClass().name().replace('_', ' ');
            notificationService.notifyOnce(Notification.Input.forRole(
                    Role.HR,
                    Notification.Kind.DRIVING_LICENCE_EXPIRING,
                    name + " " + licence.employeeName() + " akan habis",
                    name + " milik " + licence.employeeName() + " berlaku sampai "
                            + IndonesianText.date(licence.expiresOn()) + ".",
                    licence.id(),
                    licence.expiresOn().toString()));
        }
    }
}
