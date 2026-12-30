# Attendance and leaves

## Words

- **Shift**: working hours, such as 08:00 to 17:00. One that ends before it starts ends the next day.
- **Roster**: which employee has which shift on which day. The same row then takes the clock times: it is planned first and filled in later.
- **Leave**: `annual`, `sick` or `unpaid`.

  ```
  pending ──▶ approved ──▶ cancelled
     ├──────▶ rejected
     └──────▶ cancelled
  ```

## Rules

- **ATT-01** An employee has at most one shift a day, on days they are employed. A roster of several days is saved whole or not at all. A day that was clocked in stays.
- **ATT-02** Clocking in needs a shift today, once. Within the shift's tolerance nobody is late; past it, every minute since the start counts.
- **ATT-03** Clocking out closes the attendance that is open, so a night shift belongs to the day it started.
- **ATT-04** Only HR corrects clock times; the late and worked minutes follow.
- **LEV-01** Approved annual leave is at most `annual_leave_days` per calendar year, checked when asking and again when approving. Every day counts, weekends too. A leave stays within one year.
- **LEV-02** An approved leave takes the employee's calendar: no trip can be planned over it, and it can't be approved over a trip.
- **LEV-03** The status only moves along the arrows above.
- **LEV-04** Nobody decides on their own leave, except an owner.
- **LEV-05** Employees cancel their own leave while it is pending. Once approved, only HR cancels it.

## Routes

| Route | Who | What |
|---|---|---|
| `GET /v1/shifts` | everyone signed in | all shifts |
| `POST /v1/shifts` | owner, hr | `name`, `starts_at`, `ends_at`, `late_tolerance_minutes` |
| `PUT /v1/shifts/{id}` | owner, hr | like creating |
| `DELETE /v1/shifts/{id}` | owner, hr | for new rosters; old ones keep it |
| `GET /v1/attendances` | owner, hr | filters: `employee_id`, `from`, `until` |
| `POST /v1/attendances` | owner, hr | the roster: `employee_id`, `shift_id`, `work_dates` (1 to 31 dates) |
| `GET /v1/attendances/mine` | everyone signed in | filters: `from`, `until` |
| `POST /v1/attendances/clock_in` | everyone signed in | ATT-02 |
| `POST /v1/attendances/clock_out` | everyone signed in | ATT-03 |
| `PUT /v1/attendances/{id}` | owner, hr | `clock_in_at`, `clock_out_at` |
| `DELETE /v1/attendances/{id}` | owner, hr | a day that wasn't clocked in |
| `GET /v1/leaves` | owner, hr | filters: `employee_id`, `status` |
| `GET /v1/leaves/mine` | everyone signed in | filter: `status` |
| `POST /v1/leaves/mine` | everyone signed in | `leave_type`, `starts_on`, `ends_on`, `reason` |
| `POST /v1/employees/{id}/leaves` | owner, hr | HR writes one down for an employee |
| `POST /v1/leaves/{id}/approve` | owner, hr | LEV-02 |
| `POST /v1/leaves/{id}/reject` | owner, hr | LEV-04 |
| `POST /v1/leaves/{id}/cancel` | everyone signed in | LEV-05 |

## Example

```json
POST /v1/attendances
{"employee_id": "…", "shift_id": "…", "work_dates": ["2027-06-03", "2027-06-04"]}
```

## Where to look

`AttendanceController` → `AttendanceSanitizer` → `AttendanceService` → `AttendanceRepository`; `Shift.lateMinutes` is ATT-02. Tables: `shifts`, `attendances`, `leaves`, `employee_schedules`. Tests: `AttendanceApiTest`, `EmployeeRulesTest`; LEV-02 is in `TripApiTest`.
