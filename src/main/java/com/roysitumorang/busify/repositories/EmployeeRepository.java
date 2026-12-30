package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.DrivingLicence;
import com.roysitumorang.busify.models.Employee;
import com.roysitumorang.busify.models.EmploymentContract;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Position;
import com.roysitumorang.busify.models.SalaryComponent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Tables positions, employees, employment_contracts, driving_licences and salary_components. */
public final class EmployeeRepository {
    private static final String COLUMNS = """
            employees.id, employees.position_id, positions.name AS position_name, positions.job_type
            , employees.employee_number, employees.full_name, employees.national_id_number, employees.birth_date
            , employees.phone, employees.address, employees.joined_on, employees.left_on, employees.created_at
            , employees.updated_at""";
    private static final String JOINS = "JOIN positions ON positions.id = employees.position_id";
    private static final PageQuery PAGE =
            new PageQuery("employees", COLUMNS, JOINS, "employees.full_name, employees.id");
    private static final PageQuery POSITION_PAGE = new PageQuery(
            "positions",
            "positions.id, positions.name, positions.job_type, positions.created_at, positions.updated_at",
            "",
            "positions.name, positions.id");
    private static final String CONTRACT_COLUMNS = """
            id, employee_id, contract_type, lower(valid_during) AS starts_on, upper(valid_during) - 1 AS ends_on
            , base_salary, created_at, updated_at""";
    private static final String LICENCE_COLUMNS = """
            driving_licences.id, driving_licences.employee_id, employees.full_name AS employee_name
            , driving_licences.licence_class, driving_licences.licence_number, driving_licences.expires_on
            , driving_licences.created_at, driving_licences.updated_at""";
    private static final String LICENCE_FROM =
            " FROM driving_licences JOIN employees ON employees.id = driving_licences.employee_id ";
    private static final String COMPONENT_COLUMNS =
            "id, employee_id, name, kind, calculation, amount, created_at, updated_at";

    // positions

    public Page<Position> findPositions(SqlSession session, String keyword, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .add("positions.deleted_at IS NULL")
                .addKeyword("positions.name", keyword);
        return POSITION_PAGE.find(session, conditions, page, EmployeeRepository::mapPosition);
    }

    public Optional<Position> findPosition(SqlSession session, UUID id) {
        return session.findOne(
                EmployeeRepository::mapPosition,
                "SELECT id, name, job_type, created_at, updated_at FROM positions WHERE id = $1 AND deleted_at IS NULL",
                id);
    }

    public UUID insertPosition(SqlSession session, Position.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO positions (name, job_type, created_by, created_at, updated_by, updated_at)
                VALUES ($1, $2, $3, $4, $3, $4)
                RETURNING id""",
                input.name(), input.jobType(), createdBy, now);
    }

    public void updatePosition(SqlSession session, UUID id, Position.Input input, UUID updatedBy, Instant now) {
        session.execute(
                "UPDATE positions SET name = $1, job_type = $2, updated_by = $3, updated_at = $4 WHERE id = $5",
                input.name(), input.jobType(), updatedBy, now, id);
    }

    public void deletePosition(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "positions", "position", id, deletedBy, now);
    }

    public boolean hasEmployees(SqlSession session, UUID positionId) {
        return session.findOne(
                row -> true,
                "SELECT id FROM employees WHERE position_id = $1 AND deleted_at IS NULL LIMIT 1",
                positionId).isPresent();
    }

    // employees

    public Page<Employee> findEmployees(SqlSession session, Employee.Filter filter, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .add("employees.deleted_at IS NULL")
                .addIfPresent("employees.position_id = ?", filter.positionId())
                .addKeyword("employees.full_name", filter.keyword());
        return PAGE.find(session, conditions, page, EmployeeRepository::map);
    }

    /** Everyone with the job type who works on {@code date}. */
    public List<Employee.Option> findOptions(SqlSession session, Position.JobType jobType, LocalDate date) {
        return session.findAll(
                row -> new Employee.Option(
                        row.uuid("id"),
                        row.text("employee_number"),
                        row.text("full_name"),
                        row.choice("job_type", Position.JobType.class)),
                """
                SELECT employees.id, employees.employee_number, employees.full_name, positions.job_type
                FROM employees
                JOIN positions ON positions.id = employees.position_id
                WHERE positions.job_type = $1
                    AND employees.deleted_at IS NULL
                    AND employees.joined_on <= $2
                    AND (employees.left_on IS NULL OR employees.left_on >= $2)
                ORDER BY employees.full_name, employees.id""",
                jobType, date);
    }

    public Optional<Employee> findEmployee(SqlSession session, UUID id) {
        return session.findOne(
                EmployeeRepository::map,
                "SELECT " + COLUMNS + " FROM employees " + JOINS
                        + " WHERE employees.id = $1 AND employees.deleted_at IS NULL",
                id);
    }

    public UUID insert(SqlSession session, Employee.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO employees (
                    position_id, employee_number, full_name, national_id_number, birth_date, phone, address
                    , joined_on, left_on, created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $10, $11)
                RETURNING id""",
                input.positionId(), input.employeeNumber(), input.fullName(), input.nationalIdNumber(),
                input.birthDate(), input.phone(), input.address(), input.joinedOn(), input.leftOn(), createdBy, now);
    }

    public void update(SqlSession session, UUID id, Employee.Input input, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE employees SET
                    position_id = $1, employee_number = $2, full_name = $3, national_id_number = $4, birth_date = $5
                    , phone = $6, address = $7, joined_on = $8, left_on = $9, updated_by = $10, updated_at = $11
                WHERE id = $12""",
                input.positionId(), input.employeeNumber(), input.fullName(), input.nationalIdNumber(),
                input.birthDate(), input.phone(), input.address(), input.joinedOn(), input.leftOn(), updatedBy, now, id);
    }

    public void delete(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "employees", "employee", id, deletedBy, now);
    }

    // contracts

    public List<EmploymentContract> findContracts(SqlSession session, UUID employeeId) {
        return session.findAll(
                EmployeeRepository::mapContract,
                "SELECT " + CONTRACT_COLUMNS
                        + " FROM employment_contracts WHERE employee_id = $1 ORDER BY valid_during DESC",
                employeeId);
    }

    /** Every contract with at least one day from {@code from} to {@code until}. */
    public List<EmploymentContract> findContractsDuring(SqlSession session, LocalDate from, LocalDate until) {
        return session.findAll(
                EmployeeRepository::mapContract,
                "SELECT " + CONTRACT_COLUMNS + """
                 FROM employment_contracts
                WHERE valid_during && daterange($1, $2, '[]')
                ORDER BY employee_id, valid_during""",
                from, until);
    }

    public EmploymentContract insertContract(
            SqlSession session, UUID employeeId, EmploymentContract.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                EmployeeRepository::mapContract,
                """
                INSERT INTO employment_contracts (
                    employee_id, contract_type, valid_during, base_salary, created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, daterange($3, $4, '[]'), $5, $6, $7, $6, $7)
                RETURNING """ + " " + CONTRACT_COLUMNS,
                employeeId, input.contractType(), input.startsOn(), input.endsOn(), input.baseSalary(), createdBy, now);
    }

    /** Changes the last day of a contract: how a permanent contract ends. */
    public Optional<EmploymentContract> endContract(
            SqlSession session, UUID id, LocalDate endsOn, UUID updatedBy, Instant now) {
        return session.findOne(
                EmployeeRepository::mapContract,
                """
                UPDATE employment_contracts SET
                    valid_during = daterange(lower(valid_during), $1::date, '[]'), updated_by = $2, updated_at = $3
                WHERE id = $4 AND lower(valid_during) <= $1
                RETURNING """ + " " + CONTRACT_COLUMNS,
                endsOn, updatedBy, now, id);
    }

    public boolean hasContractAfter(SqlSession session, UUID employeeId, LocalDate date) {
        return session.findOne(
                row -> true,
                "SELECT id FROM employment_contracts WHERE employee_id = $1 AND lower(valid_during) > $2 LIMIT 1",
                employeeId, date).isPresent();
    }

    /** Ends the contract that runs on {@code lastDay} on that day. */
    public void endRunningContract(SqlSession session, UUID employeeId, LocalDate lastDay, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE employment_contracts SET
                    valid_during = daterange(lower(valid_during), $1::date, '[]'), updated_by = $2, updated_at = $3
                WHERE employee_id = $4 AND valid_during @> $1::date""",
                lastDay, updatedBy, now, employeeId);
    }

    // driving licences

    public List<DrivingLicence> findLicences(SqlSession session, UUID employeeId) {
        return session.findAll(
                EmployeeRepository::mapLicence,
                "SELECT " + LICENCE_COLUMNS + LICENCE_FROM + """
                WHERE driving_licences.employee_id = $1 AND driving_licences.deleted_at IS NULL
                ORDER BY driving_licences.expires_on DESC""",
                employeeId);
    }

    /** The latest licence of each class and working employee, when it expires on or before {@code date}. */
    public List<DrivingLicence> findExpiringLicences(SqlSession session, LocalDate date, LocalDate today) {
        return session.findAll(
                EmployeeRepository::mapLicence,
                """
                WITH latest AS (
                    SELECT DISTINCT ON (employee_id, licence_class) *
                    FROM driving_licences
                    WHERE deleted_at IS NULL
                    ORDER BY employee_id, licence_class, expires_on DESC
                )
                SELECT latest.*, employees.full_name AS employee_name
                FROM latest
                JOIN employees ON employees.id = latest.employee_id
                WHERE latest.expires_on <= $1
                    AND employees.deleted_at IS NULL
                    AND (employees.left_on IS NULL OR employees.left_on >= $2)
                ORDER BY latest.expires_on, latest.id""",
                date, today);
    }

    public Optional<DrivingLicence> findLicence(SqlSession session, UUID id) {
        return session.findOne(
                EmployeeRepository::mapLicence,
                "SELECT " + LICENCE_COLUMNS + LICENCE_FROM
                        + "WHERE driving_licences.id = $1 AND driving_licences.deleted_at IS NULL",
                id);
    }

    public UUID insertLicence(
            SqlSession session, UUID employeeId, DrivingLicence.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO driving_licences (
                    employee_id, licence_class, licence_number, expires_on, created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, $3, $4, $5, $6, $5, $6)
                RETURNING id""",
                employeeId, input.licenceClass(), input.licenceNumber(), input.expiresOn(), createdBy, now);
    }

    public void deleteLicence(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "driving_licences", "driving licence", id, deletedBy, now);
    }

    // salary components

    public List<SalaryComponent> findComponents(SqlSession session, UUID employeeId) {
        return session.findAll(
                EmployeeRepository::mapComponent,
                "SELECT " + COMPONENT_COLUMNS
                        + " FROM salary_components WHERE employee_id = $1 AND deleted_at IS NULL ORDER BY id",
                employeeId);
    }

    public List<SalaryComponent> findAllComponents(SqlSession session) {
        return session.findAll(
                EmployeeRepository::mapComponent,
                "SELECT " + COMPONENT_COLUMNS + " FROM salary_components WHERE deleted_at IS NULL ORDER BY id");
    }

    public SalaryComponent insertComponent(
            SqlSession session, UUID employeeId, SalaryComponent.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                EmployeeRepository::mapComponent,
                """
                INSERT INTO salary_components (
                    employee_id, name, kind, calculation, amount, created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, $3, $4, $5, $6, $7, $6, $7)
                RETURNING """ + " " + COMPONENT_COLUMNS,
                employeeId, input.name(), input.kind(), input.calculation(), input.amount(), createdBy, now);
    }

    public void deleteComponent(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "salary_components", "salary component", id, deletedBy, now);
    }

    private static Position mapPosition(ResultRow row) {
        return new Position(
                row.uuid("id"),
                row.text("name"),
                row.choice("job_type", Position.JobType.class),
                row.time("created_at"),
                row.time("updated_at"));
    }

    private static Employee map(ResultRow row) {
        return new Employee(
                row.uuid("id"),
                row.uuid("position_id"),
                row.text("position_name"),
                row.choice("job_type", Position.JobType.class),
                row.text("employee_number"),
                row.text("full_name"),
                row.text("national_id_number"),
                row.date("birth_date"),
                row.text("phone"),
                row.text("address"),
                row.date("joined_on"),
                row.date("left_on"),
                row.time("created_at"),
                row.time("updated_at"));
    }

    private static EmploymentContract mapContract(ResultRow row) {
        return new EmploymentContract(
                row.uuid("id"),
                row.uuid("employee_id"),
                row.choice("contract_type", EmploymentContract.Type.class),
                row.date("starts_on"),
                row.date("ends_on"),
                row.number("base_salary"),
                row.time("created_at"),
                row.time("updated_at"));
    }

    private static DrivingLicence mapLicence(ResultRow row) {
        return new DrivingLicence(
                row.uuid("id"),
                row.uuid("employee_id"),
                row.text("employee_name"),
                row.choice("licence_class", DrivingLicence.LicenceClass.class),
                row.text("licence_number"),
                row.date("expires_on"),
                row.time("created_at"),
                row.time("updated_at"));
    }

    private static SalaryComponent mapComponent(ResultRow row) {
        return new SalaryComponent(
                row.uuid("id"),
                row.uuid("employee_id"),
                row.text("name"),
                row.choice("kind", SalaryComponent.Kind.class),
                row.choice("calculation", SalaryComponent.Calculation.class),
                row.number("amount"),
                row.time("created_at"),
                row.time("updated_at"));
    }
}
