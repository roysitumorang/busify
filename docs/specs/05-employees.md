# Employees

Who works for the company, as what, under which contract, and with which licence.

## Words

- **Position**: a job such as "Senior driver", with a **job type** (`driver`, `conductor`, `mechanic`, `office`) that says what its people may be assigned to.
- **Contract**: `permanent` (no end) or `fixed_term`, with the base salary. The payroll reads it.
- **Driving licence**: Indonesian SIM: `a`, `a_umum`, `b1`, `b1_umum`, `b2`, `b2_umum`.

## Rules

- **HR-01** An employee number and a national id number (NIK, 16 digits) belong to one employee. An employee is at least 18 when they join.
- **HR-02** A position with employees keeps its job type and can't be deleted.
- **HR-03** An employee has one contract at a time; PostgreSQL refuses periods that overlap. A fixed term has an end, a permanent contract doesn't, until it is ended.
- **HR-04** Setting the last working day (`left_on`) ends the running contract on that day, so the pay stops with it. It is refused while the employee has a trip, a leave or a new contract after it. An employee with plans can't be deleted. Their account stays: an owner deletes it.
- **HR-05** To drive a bus, an employee needs a `b1_umum` or `b2_umum` licence that is valid until the day the trip arrives, that day included.
- **HR-06** Only HR sees employees' private data. Ticketing and mechanics get `/v1/employees/options`: the names they can assign.

## Routes

| Route | Who | What |
|---|---|---|
| `GET /v1/positions` | owner, hr | filter: `q` |
| `POST /v1/positions` | owner, hr | `name`, `job_type` |
| `PUT /v1/positions/{id}` | owner, hr | like creating |
| `DELETE /v1/positions/{id}` | owner, hr | HR-02 |
| `GET /v1/employees` | owner, hr | filters: `q`, `position_id` |
| `POST /v1/employees` | owner, hr | see the example |
| `GET /v1/employees/options` | owner, ticketing, mechanic, hr | `job_type`: who works today, id, number and name only |
| `GET /v1/employees/{id}` | owner, hr | one employee |
| `PUT /v1/employees/{id}` | owner, hr | like creating, with `left_on` |
| `DELETE /v1/employees/{id}` | owner, hr | an employee typed in by mistake; use `left_on` for one who leaves |
| `GET /v1/employees/{id}/contracts` | owner, hr | the newest first |
| `POST /v1/employees/{id}/contracts` | owner, hr | `contract_type`, `starts_on`, `ends_on`, `base_salary` |
| `PUT /v1/contracts/{id}/end` | owner, hr | `ends_on`: the last day |
| `GET /v1/employees/{id}/driving_licences` | owner, hr | the one that expires last first |
| `POST /v1/employees/{id}/driving_licences` | owner, hr | `licence_class`, `licence_number`, `expires_on`; a renewal is a new one |
| `DELETE /v1/driving_licences/{id}` | owner, hr | a licence typed in by mistake |
| `GET /v1/employees/{id}/salary_components` | owner, hr | allowances and deductions, see 06-payroll.md |
| `POST /v1/employees/{id}/salary_components` | owner, hr | `name`, `kind`, `calculation`, `amount` |
| `DELETE /v1/salary_components/{id}` | owner, hr | from the next calculation on |

## Example

```json
POST /v1/employees
{"position_id": "…", "employee_number": "D-014", "full_name": "Budi Santoso",
 "national_id_number": "1271012345670001", "birth_date": "1990-01-31", "phone": "081234567890",
 "joined_on": "2027-01-04"}
```

## Where to look

`EmployeeController` → `EmployeeSanitizer` → `EmployeeService` → `EmployeeRepository`; `DrivingLicence.allowBusOn` is HR-05. Tables: `positions`, `employees`, `employment_contracts`, `driving_licences`, `salary_components`, `employee_schedules`. Tests: `EmployeeApiTest`, `EmployeeRulesTest`.
