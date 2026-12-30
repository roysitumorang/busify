package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.ServiceSchedule;
import com.roysitumorang.busify.models.WorkOrder;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Tables service_schedules and work_orders. */
public final class MaintenanceRepository {
    private static final String SCHEDULE_COLUMNS = """
            service_schedules.id, service_schedules.bus_id, buses.registration_number, service_schedules.name
            , service_schedules.interval_km, service_schedules.interval_days, service_schedules.last_service_km
            , service_schedules.last_service_on, service_schedules.next_service_km
            , service_schedules.next_service_on, buses.odometer_km, service_schedules.created_at
            , service_schedules.updated_at""";
    private static final String SCHEDULE_FROM =
            " FROM service_schedules JOIN buses ON buses.id = service_schedules.bus_id ";

    private static final String WORK_ORDER_COLUMNS = """
            work_orders.id, work_orders.number, work_orders.bus_id, buses.registration_number
            , work_orders.service_schedule_id, work_orders.mechanic_id, work_orders.work_type
            , work_orders.description, work_orders.status, work_orders.planned_start_at, work_orders.planned_end_at
            , work_orders.started_at, work_orders.completed_at, work_orders.odometer_km, work_orders.parts_cost
            , work_orders.labor_cost, work_orders.total_cost, work_orders.notes, work_orders.created_at
            , work_orders.updated_at""";
    private static final String WORK_ORDER_JOINS = "JOIN buses ON buses.id = work_orders.bus_id";
    private static final PageQuery WORK_ORDER_PAGE =
            new PageQuery("work_orders", WORK_ORDER_COLUMNS, WORK_ORDER_JOINS, "work_orders.id DESC");

    public List<ServiceSchedule> findSchedulesOfBus(SqlSession session, UUID busId) {
        return session.findAll(
                MaintenanceRepository::mapSchedule,
                "SELECT " + SCHEDULE_COLUMNS + SCHEDULE_FROM
                        + "WHERE service_schedules.bus_id = $1 AND service_schedules.deleted_at IS NULL"
                        + " ORDER BY service_schedules.name",
                busId);
    }

    public Optional<ServiceSchedule> findSchedule(SqlSession session, UUID id) {
        return session.findOne(
                MaintenanceRepository::mapSchedule,
                "SELECT " + SCHEDULE_COLUMNS + SCHEDULE_FROM
                        + "WHERE service_schedules.id = $1 AND service_schedules.deleted_at IS NULL",
                id);
    }

    /** Services of active buses that are due within {@code reminderKm} or by {@code date}. */
    public List<ServiceSchedule> findDueSchedules(SqlSession session, int reminderKm, LocalDate date) {
        return session.findAll(
                MaintenanceRepository::mapSchedule,
                "SELECT " + SCHEDULE_COLUMNS + SCHEDULE_FROM + """
                WHERE service_schedules.deleted_at IS NULL
                    AND buses.deleted_at IS NULL
                    AND buses.status = 'active'
                    AND (
                        buses.odometer_km >= service_schedules.next_service_km - $1
                        OR service_schedules.next_service_on <= $2
                    )
                ORDER BY service_schedules.next_service_on, service_schedules.id""",
                reminderKm, date);
    }

    public UUID insertSchedule(
            SqlSession session, UUID busId, ServiceSchedule.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO service_schedules (
                    bus_id, name, interval_km, interval_days, last_service_km, last_service_on
                    , created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $7, $8)
                RETURNING id""",
                busId, input.name(), input.intervalKm(), input.intervalDays(), input.lastServiceKm(),
                input.lastServiceOn(), createdBy, now);
    }

    public void updateSchedule(
            SqlSession session, UUID id, ServiceSchedule.Input input, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE service_schedules SET
                    name = $1, interval_km = $2, interval_days = $3, last_service_km = $4, last_service_on = $5
                    , updated_by = $6, updated_at = $7
                WHERE id = $8""",
                input.name(), input.intervalKm(), input.intervalDays(), input.lastServiceKm(), input.lastServiceOn(),
                updatedBy, now, id);
    }

    public void restartSchedule(SqlSession session, UUID id, int serviceKm, LocalDate serviceOn) {
        session.execute(
                "UPDATE service_schedules SET last_service_km = $1, last_service_on = $2 WHERE id = $3",
                serviceKm, serviceOn, id);
    }

    public void deleteSchedule(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "service_schedules", "service schedule", id, deletedBy, now);
    }

    public Page<WorkOrder> findWorkOrders(SqlSession session, WorkOrder.Filter filter, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .addIfPresent("work_orders.bus_id = ?", filter.busId())
                .addIfPresent("work_orders.status = ?", filter.status());
        return WORK_ORDER_PAGE.find(session, conditions, page, MaintenanceRepository::mapWorkOrder);
    }

    public Optional<WorkOrder> findWorkOrder(SqlSession session, UUID id) {
        return session.findOne(
                MaintenanceRepository::mapWorkOrder,
                "SELECT " + WORK_ORDER_COLUMNS + " FROM work_orders " + WORK_ORDER_JOINS + " WHERE work_orders.id = $1",
                id);
    }

    public Optional<WorkOrder> lockWorkOrder(SqlSession session, UUID id) {
        return session.findOne(
                MaintenanceRepository::mapWorkOrder,
                "SELECT " + WORK_ORDER_COLUMNS + " FROM work_orders " + WORK_ORDER_JOINS
                        + " WHERE work_orders.id = $1 FOR UPDATE OF work_orders",
                id);
    }

    public boolean isInWorkshop(SqlSession session, UUID busId) {
        return session.findOne(
                row -> true,
                "SELECT id FROM work_orders WHERE bus_id = $1 AND status = 'in_progress' LIMIT 1",
                busId).isPresent();
    }

    public UUID insertWorkOrder(SqlSession session, WorkOrder.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO work_orders (
                    bus_id, service_schedule_id, mechanic_id, work_type, description, status
                    , planned_start_at, planned_end_at, created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, $3, $4, $5, 'planned', $6, $7, $8, $9, $8, $9)
                RETURNING id""",
                input.busId(), input.serviceScheduleId(), input.mechanicId(), input.workType(), input.description(),
                input.plannedStartAt(), input.plannedEndAt(), createdBy, now);
    }

    public void updatePlannedTime(
            SqlSession session, UUID id, Instant plannedStartAt, Instant plannedEndAt, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE work_orders SET planned_start_at = $1, planned_end_at = $2, updated_by = $3, updated_at = $4
                WHERE id = $5""",
                plannedStartAt, plannedEndAt, updatedBy, now, id);
    }

    public void start(SqlSession session, UUID id, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE work_orders SET status = 'in_progress', started_at = $1, updated_by = $2, updated_at = $1
                WHERE id = $3""",
                now, updatedBy, id);
    }

    public void addPartsCost(SqlSession session, UUID id, long cost, UUID updatedBy, Instant now) {
        session.execute(
                "UPDATE work_orders SET parts_cost = parts_cost + $1, updated_by = $2, updated_at = $3 WHERE id = $4",
                cost, updatedBy, now, id);
    }

    public void complete(SqlSession session, UUID id, WorkOrder.Completion completion, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE work_orders SET
                    status = 'completed', completed_at = $1, odometer_km = $2, labor_cost = $3, notes = $4
                    , updated_by = $5, updated_at = $1
                WHERE id = $6""",
                now, completion.odometerKm(), completion.laborCost(), completion.notes(), updatedBy, id);
    }

    public void cancel(SqlSession session, UUID id, String reason, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE work_orders SET status = 'cancelled', parts_cost = 0, notes = $1, updated_by = $2, updated_at = $3
                WHERE id = $4""",
                reason, updatedBy, now, id);
    }

    private static ServiceSchedule mapSchedule(ResultRow row) {
        return new ServiceSchedule(
                row.uuid("id"),
                row.uuid("bus_id"),
                row.text("registration_number"),
                row.text("name"),
                row.optionalInteger("interval_km"),
                row.optionalInteger("interval_days"),
                row.integer("last_service_km"),
                row.date("last_service_on"),
                row.optionalInteger("next_service_km"),
                row.date("next_service_on"),
                row.integer("odometer_km"),
                row.time("created_at"),
                row.time("updated_at"));
    }

    private static WorkOrder mapWorkOrder(ResultRow row) {
        return new WorkOrder(
                row.uuid("id"),
                row.number("number"),
                row.uuid("bus_id"),
                row.text("registration_number"),
                row.uuid("service_schedule_id"),
                row.uuid("mechanic_id"),
                row.choice("work_type", WorkOrder.Type.class),
                row.text("description"),
                row.choice("status", WorkOrder.Status.class),
                row.time("planned_start_at"),
                row.time("planned_end_at"),
                row.time("started_at"),
                row.time("completed_at"),
                row.optionalInteger("odometer_km"),
                row.number("parts_cost"),
                row.number("labor_cost"),
                row.number("total_cost"),
                row.text("notes"),
                row.time("created_at"),
                row.time("updated_at"));
    }
}
