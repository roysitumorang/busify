package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.helper.IndonesianText;
import com.roysitumorang.busify.models.Bus;
import com.roysitumorang.busify.models.Employee;
import com.roysitumorang.busify.models.EventName;
import com.roysitumorang.busify.models.Notification;
import com.roysitumorang.busify.models.OdometerReading;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Position;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.ServiceSchedule;
import com.roysitumorang.busify.models.Setting;
import com.roysitumorang.busify.models.WorkOrder;
import com.roysitumorang.busify.repositories.CalendarRepository;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.EmployeeRepository;
import com.roysitumorang.busify.repositories.MaintenanceRepository;
import com.roysitumorang.busify.repositories.SettingRepository;
import com.roysitumorang.busify.repositories.SqlSession;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Regular services and work orders. Rules: docs/specs/04-maintenance.md. */
public final class MaintenanceService {
    private final Database database;
    private final MaintenanceRepository maintenanceRepository;
    private final CalendarRepository calendarRepository;
    private final EmployeeRepository employeeRepository;
    private final SettingRepository settingRepository;
    private final BusService busService;
    private final SparePartService sparePartService;
    private final EventService eventService;
    private final NotificationService notificationService;
    private final CompanyClock clock;

    public MaintenanceService(
            Database database,
            MaintenanceRepository maintenanceRepository,
            CalendarRepository calendarRepository,
            EmployeeRepository employeeRepository,
            SettingRepository settingRepository,
            BusService busService,
            SparePartService sparePartService,
            EventService eventService,
            NotificationService notificationService,
            CompanyClock clock) {
        this.database = database;
        this.maintenanceRepository = maintenanceRepository;
        this.calendarRepository = calendarRepository;
        this.employeeRepository = employeeRepository;
        this.settingRepository = settingRepository;
        this.busService = busService;
        this.sparePartService = sparePartService;
        this.eventService = eventService;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    /** A service schedule with how due it is today. */
    public record ScheduleStatus(ServiceSchedule schedule, ServiceSchedule.Due due) {
    }

    public List<ScheduleStatus> findSchedulesOfBus(UUID busId) {
        busService.findBus(busId);
        return withStatus(maintenanceRepository.findSchedulesOfBus(database, busId));
    }

    /** Everything overdue or due soon, over all active buses. */
    public List<ScheduleStatus> findDueSchedules() {
        Setting setting = settingRepository.find(database);
        return withStatus(maintenanceRepository.findDueSchedules(
                database, setting.reminderKm(), clock.today().plusDays(setting.reminderDays())));
    }

    private List<ScheduleStatus> withStatus(List<ServiceSchedule> schedules) {
        Setting setting = settingRepository.find(database);
        return schedules.stream()
                .map(schedule -> new ScheduleStatus(
                        schedule, schedule.dueOn(clock.today(), setting.reminderKm(), setting.reminderDays())))
                .toList();
    }

    public ServiceSchedule findSchedule(UUID id) {
        return maintenanceRepository.findSchedule(database, id)
                .orElseThrow(() -> ApplicationException.notFound("service schedule"));
    }

    public ServiceSchedule createSchedule(UUID busId, ServiceSchedule.Input input, UUID createdBy) {
        busService.findBus(busId);
        return findSchedule(maintenanceRepository.insertSchedule(database, busId, input, createdBy, clock.now()));
    }

    public ServiceSchedule updateSchedule(UUID id, ServiceSchedule.Input input, UUID updatedBy) {
        findSchedule(id);
        maintenanceRepository.updateSchedule(database, id, input, updatedBy, clock.now());
        return findSchedule(id);
    }

    public void deleteSchedule(UUID id, UUID deletedBy) {
        maintenanceRepository.deleteSchedule(database, id, deletedBy, clock.now());
    }

    public Page<WorkOrder> findWorkOrders(WorkOrder.Filter filter, PageRequest page) {
        return maintenanceRepository.findWorkOrders(database, filter, page);
    }

    public WorkOrder.Detail findWorkOrder(UUID id) {
        WorkOrder workOrder = maintenanceRepository.findWorkOrder(database, id)
                .orElseThrow(() -> ApplicationException.notFound("work order"));
        return new WorkOrder.Detail(workOrder, sparePartService.findMovementsOfWorkOrder(id));
    }

    public WorkOrder.Detail createWorkOrder(WorkOrder.Input input, UUID createdBy) {
        Bus bus = busService.findBus(input.busId());
        if (bus.status() != Bus.Status.ACTIVE) {
            throw ApplicationException.ruleBroken("the bus is retired");
        }
        if (input.serviceScheduleId() != null && !findSchedule(input.serviceScheduleId()).busId().equals(bus.id())) {
            throw ApplicationException.ruleBroken("the service schedule belongs to another bus");
        }
        if (input.mechanicId() != null) {
            requireMechanic(input.mechanicId());
        }
        UUID id = database.inTransaction(transaction -> {
            UUID workOrderId = maintenanceRepository.insertWorkOrder(transaction, input, createdBy, clock.now());
            // MNT-02: refused when the bus is on a trip or in another work order at that time
            calendarRepository.takeBus(
                    transaction,
                    bus.id(),
                    CalendarRepository.BusPurpose.WORK_ORDER,
                    workOrderId,
                    input.plannedStartAt(),
                    input.plannedEndAt());
            return workOrderId;
        });
        return findWorkOrder(id);
    }

    /** MNT-10 */
    private void requireMechanic(UUID employeeId) {
        Employee employee = employeeRepository.findEmployee(database, employeeId)
                .orElseThrow(() -> ApplicationException.notFound("employee"));
        if (employee.jobType() != Position.JobType.MECHANIC || !employee.worksOn(clock.today())) {
            throw ApplicationException.ruleBroken(employee.fullName() + " isn't a working mechanic");
        }
    }

    /** Moves the planned time, for instance when the work takes longer than thought. */
    public WorkOrder.Detail reschedule(UUID id, Instant plannedStartAt, Instant plannedEndAt, UUID updatedBy) {
        database.inTransaction(transaction -> {
            WorkOrder workOrder = lock(transaction, id);
            if (workOrder.status() != WorkOrder.Status.PLANNED && workOrder.status() != WorkOrder.Status.IN_PROGRESS) {
                throw ApplicationException.ruleBroken("the work order is already " + workOrder.status().value());
            }
            maintenanceRepository.updatePlannedTime(
                    transaction, id, plannedStartAt, plannedEndAt, updatedBy, clock.now());
            calendarRepository.moveBus(transaction, id, plannedStartAt, plannedEndAt);
            return null;
        });
        return findWorkOrder(id);
    }

    public WorkOrder.Detail start(UUID id, UUID startedBy) {
        database.inTransaction(transaction -> {
            Instant now = clock.now();
            WorkOrder workOrder = lockForChange(transaction, id, WorkOrder.Status.IN_PROGRESS);
            if (!now.isBefore(workOrder.plannedEndAt())) {
                throw ApplicationException.ruleBroken("the planned time is over, please reschedule the work order first");
            }
            maintenanceRepository.start(transaction, id, startedBy, now);
            // started early: the bus is taken from now on
            if (now.isBefore(workOrder.plannedStartAt())) {
                calendarRepository.moveBus(transaction, id, now, workOrder.plannedEndAt());
            }
            return null;
        });
        return findWorkOrder(id);
    }

    /** MNT-04 */
    public WorkOrder.Detail usePart(UUID id, UUID sparePartId, int quantity, UUID usedBy) {
        database.inTransaction(transaction -> {
            WorkOrder workOrder = lock(transaction, id);
            if (workOrder.status() != WorkOrder.Status.IN_PROGRESS) {
                throw ApplicationException.ruleBroken("parts can be used only while the work order is in progress");
            }
            long cost = sparePartService.use(transaction, sparePartId, quantity, id, usedBy);
            maintenanceRepository.addPartsCost(transaction, id, cost, usedBy, clock.now());
            return null;
        });
        return findWorkOrder(id);
    }

    /** MNT-06 */
    public WorkOrder.Detail complete(UUID id, WorkOrder.Completion completion, UUID completedBy) {
        database.inTransaction(transaction -> {
            Instant now = clock.now();
            WorkOrder workOrder = lockForChange(transaction, id, WorkOrder.Status.COMPLETED);
            maintenanceRepository.complete(transaction, id, completion, completedBy, now);
            busService.recordOdometer(
                    transaction,
                    workOrder.busId(),
                    completion.odometerKm(),
                    OdometerReading.Source.WORK_ORDER,
                    completedBy);
            if (workOrder.serviceScheduleId() != null) {
                maintenanceRepository.restartSchedule(
                        transaction, workOrder.serviceScheduleId(), completion.odometerKm(), clock.today());
            }
            // finished early: the bus is free again
            calendarRepository.endBus(transaction, id, now);
            eventService.publish(transaction, EventName.WORK_ORDER_COMPLETED, id);
            return null;
        });
        return findWorkOrder(id);
    }

    /** MNT-07 */
    public WorkOrder.Detail cancel(UUID id, String reason, UUID cancelledBy) {
        database.inTransaction(transaction -> {
            lockForChange(transaction, id, WorkOrder.Status.CANCELLED);
            sparePartService.returnPartsOf(transaction, id, cancelledBy);
            maintenanceRepository.cancel(transaction, id, reason, cancelledBy, clock.now());
            calendarRepository.releaseBus(transaction, id);
            return null;
        });
        return findWorkOrder(id);
    }

    private WorkOrder lock(SqlSession transaction, UUID id) {
        return maintenanceRepository.lockWorkOrder(transaction, id)
                .orElseThrow(() -> ApplicationException.notFound("work order"));
    }

    /** MNT-03 */
    private WorkOrder lockForChange(SqlSession transaction, UUID id, WorkOrder.Status next) {
        WorkOrder workOrder = lock(transaction, id);
        if (!workOrder.status().canBecome(next)) {
            throw ApplicationException.ruleBroken(
                    "a work order that is " + workOrder.status().value() + " can't become " + next.value());
        }
        return workOrder;
    }

    /** NTF-01: runs every day. */
    public void remindDueServices() {
        for (ScheduleStatus status : findDueSchedules()) {
            ServiceSchedule schedule = status.schedule();
            String limits = Stream.of(
                            schedule.nextServiceKm() == null ? null : "pada " + schedule.nextServiceKm() + " km",
                            schedule.nextServiceOn() == null ? null : "tanggal " + IndonesianText.date(schedule.nextServiceOn()))
                    .filter(Objects::nonNull)
                    .collect(Collectors.joining(" atau "));
            notificationService.notifyOnce(Notification.Input.forRole(
                    Role.MECHANIC,
                    Notification.Kind.SERVICE_DUE,
                    "Servis " + schedule.name() + " bus " + schedule.registrationNumber(),
                    "Bus " + schedule.registrationNumber() + " perlu servis " + schedule.name() + " " + limits
                            + "; odometer sekarang " + schedule.odometerKm() + " km.",
                    schedule.id(),
                    limits));
        }
    }
}
