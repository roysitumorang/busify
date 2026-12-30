package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.helper.IndonesianText;
import com.roysitumorang.busify.models.Attendance;
import com.roysitumorang.busify.models.CurrentUser;
import com.roysitumorang.busify.models.Employee;
import com.roysitumorang.busify.models.Leave;
import com.roysitumorang.busify.models.Notification;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.Shift;
import com.roysitumorang.busify.repositories.AttendanceRepository;
import com.roysitumorang.busify.repositories.CalendarRepository;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.SettingRepository;
import com.roysitumorang.busify.repositories.SqlSession;
import com.roysitumorang.busify.router.Access;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Shifts, the roster, clocking in and out, and leaves. Rules: docs/specs/07-attendance-and-leaves.md. */
public final class AttendanceService {
    private final Database database;
    private final AttendanceRepository attendanceRepository;
    private final CalendarRepository calendarRepository;
    private final SettingRepository settingRepository;
    private final EmployeeService employeeService;
    private final NotificationService notificationService;
    private final CompanyClock clock;

    public AttendanceService(
            Database database,
            AttendanceRepository attendanceRepository,
            CalendarRepository calendarRepository,
            SettingRepository settingRepository,
            EmployeeService employeeService,
            NotificationService notificationService,
            CompanyClock clock) {
        this.database = database;
        this.attendanceRepository = attendanceRepository;
        this.calendarRepository = calendarRepository;
        this.settingRepository = settingRepository;
        this.employeeService = employeeService;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    public List<Shift> findShifts() {
        return attendanceRepository.findShifts(database);
    }

    public Shift createShift(Shift.Input input, UUID createdBy) {
        return attendanceRepository.insertShift(database, input, createdBy, clock.now());
    }

    public Shift updateShift(UUID id, Shift.Input input, UUID updatedBy) {
        return attendanceRepository.updateShift(database, id, input, updatedBy, clock.now())
                .orElseThrow(() -> ApplicationException.notFound("shift"));
    }

    public void deleteShift(UUID id, UUID deletedBy) {
        attendanceRepository.deleteShift(database, id, deletedBy, clock.now());
    }

    public Page<Attendance> findAttendances(Attendance.Filter filter, PageRequest page) {
        return attendanceRepository.findAttendances(database, filter, page);
    }

    public Attendance findAttendance(UUID id) {
        return attendanceRepository.findAttendance(database, id)
                .orElseThrow(() -> ApplicationException.notFound("attendance"));
    }

    /** ATT-01: plans a shift for each date, all or none. */
    public List<Attendance> createRoster(Attendance.RosterInput input, UUID createdBy) {
        Employee employee = employeeService.findEmployee(input.employeeId());
        attendanceRepository.findShift(database, input.shiftId())
                .orElseThrow(() -> ApplicationException.notFound("shift"));
        return database.inTransaction(transaction -> {
            List<Attendance> roster = new ArrayList<>();
            for (LocalDate workDate : input.workDates()) {
                if (!employee.worksOn(workDate)) {
                    throw ApplicationException.ruleBroken(employee.fullName() + " isn't employed on " + workDate);
                }
                attendanceRepository.insertRoster(
                        transaction, employee.id(), input.shiftId(), workDate, createdBy, clock.now());
                roster.add(attendanceRepository.findOfDate(transaction, employee.id(), workDate).orElseThrow());
            }
            return roster;
        });
    }

    public void deleteFromRoster(UUID id) {
        if (!attendanceRepository.deleteUnused(database, id)) {
            throw ApplicationException.ruleBroken("there is no such day on the roster, or it was clocked in already");
        }
    }

    /** ATT-02 */
    public Attendance clockIn(CurrentUser currentUser) {
        UUID employeeId = currentUser.requireEmployeeId();
        Attendance attendance = attendanceRepository.findOfDate(database, employeeId, clock.today())
                .orElseThrow(() -> ApplicationException.ruleBroken("you have no shift today"));
        if (attendance.clockInAt() != null) {
            throw ApplicationException.ruleBroken("you already clocked in");
        }
        return saveClock(attendance, clock.now(), null, currentUser.id());
    }

    /** ATT-03: closes the open attendance, which a night shift started yesterday. */
    public Attendance clockOut(CurrentUser currentUser) {
        Attendance attendance = attendanceRepository.findOpen(database, currentUser.requireEmployeeId())
                .orElseThrow(() -> ApplicationException.ruleBroken("you haven't clocked in"));
        return saveClock(attendance, attendance.clockInAt(), clock.now(), currentUser.id());
    }

    /** ATT-04 */
    public Attendance correct(UUID id, Attendance.Correction correction, UUID correctedBy) {
        return saveClock(findAttendance(id), correction.clockInAt(), correction.clockOutAt(), correctedBy);
    }

    private Attendance saveClock(Attendance attendance, Instant clockInAt, Instant clockOutAt, UUID savedBy) {
        Instant shiftStart = clock.at(attendance.workDate(), attendance.startsAt());
        attendanceRepository.updateClock(
                database,
                attendance.id(),
                clockInAt,
                clockOutAt,
                Shift.lateMinutes(shiftStart, attendance.lateToleranceMinutes(), clockInAt),
                clockOutAt == null ? 0 : Shift.workedMinutes(clockInAt, clockOutAt),
                savedBy,
                clock.now());
        return findAttendance(attendance.id());
    }

    public Page<Leave> findLeaves(Leave.Filter filter, PageRequest page) {
        return attendanceRepository.findLeaves(database, filter, page);
    }

    public Leave findLeave(UUID id) {
        return attendanceRepository.findLeave(database, id).orElseThrow(() -> ApplicationException.notFound("leave"));
    }

    public Leave requestLeave(UUID employeeId, Leave.Input input, UUID createdBy) {
        Employee employee = employeeService.findEmployee(employeeId);
        UUID id = database.inTransaction(transaction -> {
            requireQuota(transaction, employeeId, input.leaveType(), input.startsOn(), input.dayCount());
            UUID leaveId = attendanceRepository.insertLeave(transaction, employeeId, input, createdBy, clock.now());
            notificationService.notifyOnce(transaction, Notification.Input.forRole(
                    Role.HR,
                    Notification.Kind.LEAVE_REQUESTED,
                    employee.fullName() + " mengajukan cuti",
                    IndonesianText.date(input.startsOn()) + " sampai " + IndonesianText.date(input.endsOn()) + ": "
                            + input.reason(),
                    leaveId,
                    "requested"));
            return leaveId;
        });
        return findLeave(id);
    }

    /** LEV-02: an approved leave takes the employee's calendar, so no trip can be planned over it. */
    public Leave approveLeave(UUID id, CurrentUser currentUser) {
        database.inTransaction(transaction -> {
            Leave leave = lockForChange(transaction, id, Leave.Status.APPROVED);
            requireNotOwnLeave(leave, currentUser);
            requireQuota(transaction, leave.employeeId(), leave.leaveType(), leave.startsOn(), leave.dayCount());
            attendanceRepository.updateLeaveStatus(
                    transaction, id, Leave.Status.APPROVED, currentUser.id(), clock.now());
            calendarRepository.takeEmployee(
                    transaction,
                    leave.employeeId(),
                    CalendarRepository.EmployeePurpose.LEAVE,
                    id,
                    clock.startOf(leave.startsOn()),
                    clock.startOf(leave.endsOn().plusDays(1)));
            tellDecision(transaction, leave, "disetujui");
            return null;
        });
        return findLeave(id);
    }

    public Leave rejectLeave(UUID id, CurrentUser currentUser) {
        database.inTransaction(transaction -> {
            Leave leave = lockForChange(transaction, id, Leave.Status.REJECTED);
            requireNotOwnLeave(leave, currentUser);
            attendanceRepository.updateLeaveStatus(
                    transaction, id, Leave.Status.REJECTED, currentUser.id(), clock.now());
            tellDecision(transaction, leave, "ditolak");
            return null;
        });
        return findLeave(id);
    }

    /** NTF-03 */
    private void tellDecision(SqlSession transaction, Leave leave, String decision) {
        notificationService.notifyEmployee(
                transaction,
                leave.employeeId(),
                Notification.Kind.LEAVE_DECIDED,
                "Cuti Anda " + decision,
                IndonesianText.date(leave.startsOn()) + " sampai " + IndonesianText.date(leave.endsOn()) + ".",
                leave.id(),
                decision);
    }

    /** LEV-05: employees cancel their own pending leave; HR also cancels an approved one. */
    public Leave cancelLeave(UUID id, CurrentUser currentUser) {
        database.inTransaction(transaction -> {
            Leave leave = attendanceRepository.lockLeave(transaction, id)
                    .orElseThrow(() -> ApplicationException.notFound("leave"));
            boolean isStaff = Access.only(Role.HR).allows(currentUser.role());
            boolean isOwnLeave = leave.employeeId().equals(currentUser.employeeId());
            if (!isStaff && !isOwnLeave) {
                throw ApplicationException.notFound("leave");
            }
            if (!isStaff && leave.status() != Leave.Status.PENDING) {
                throw ApplicationException.ruleBroken("only HR can cancel a leave that is " + leave.status().value());
            }
            requireChange(leave, Leave.Status.CANCELLED);
            attendanceRepository.updateLeaveStatus(
                    transaction, id, Leave.Status.CANCELLED, currentUser.id(), clock.now());
            calendarRepository.releaseEmployees(transaction, id);
            return null;
        });
        return findLeave(id);
    }

    /** LEV-01 */
    private void requireQuota(
            SqlSession session, UUID employeeId, Leave.Type type, LocalDate startsOn, int dayCount) {
        if (type != Leave.Type.ANNUAL) {
            return;
        }
        int quota = settingRepository.find(session).annualLeaveDays();
        int used = attendanceRepository.countAnnualLeaveDays(session, employeeId, startsOn.getYear());
        if (!Leave.fitsQuota(used, dayCount, quota)) {
            throw ApplicationException.ruleBroken(
                    "only " + Math.max(quota - used, 0) + " days of annual leave are left in " + startsOn.getYear());
        }
    }

    /** LEV-04: an owner may, because nobody is above them. */
    private static void requireNotOwnLeave(Leave leave, CurrentUser currentUser) {
        if (currentUser.role() != Role.OWNER && leave.employeeId().equals(currentUser.employeeId())) {
            throw ApplicationException.ruleBroken("you can't decide on your own leave");
        }
    }

    private Leave lockForChange(SqlSession transaction, UUID id, Leave.Status next) {
        Leave leave = attendanceRepository.lockLeave(transaction, id)
                .orElseThrow(() -> ApplicationException.notFound("leave"));
        requireChange(leave, next);
        return leave;
    }

    /** LEV-03 */
    private static void requireChange(Leave leave, Leave.Status next) {
        if (!leave.status().canBecome(next)) {
            throw ApplicationException.ruleBroken(
                    "a leave that is " + leave.status().value() + " can't become " + next.value());
        }
    }
}
