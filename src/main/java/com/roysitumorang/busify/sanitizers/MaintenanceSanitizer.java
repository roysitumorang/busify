package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.models.ServiceSchedule;
import com.roysitumorang.busify.models.WorkOrder;
import com.roysitumorang.busify.router.RequestBody;
import java.time.Instant;
import java.util.UUID;

/** Reads the bodies of the service schedule and work order routes. */
public final class MaintenanceSanitizer {
    private MaintenanceSanitizer() {
    }

    public record PlannedTime(Instant startAt, Instant endAt) {
    }

    public record PartUsage(UUID sparePartId, int quantity) {
    }

    public static ServiceSchedule.Input schedule(RequestBody body) {
        ServiceSchedule.Input input = new ServiceSchedule.Input(
                body.text("name", 100),
                body.optionalInteger("interval_km", 1, 1_000_000),
                body.optionalInteger("interval_days", 1, 3_650),
                body.integer("last_service_km", 0, BusSanitizer.MAXIMUM_KM),
                body.date("last_service_on"));
        body.require(
                input.intervalKm() != null || input.intervalDays() != null,
                "interval_km",
                "is required, or interval_days, or both");
        body.finish();
        return input;
    }

    public static WorkOrder.Input workOrder(RequestBody body) {
        PlannedTime time = readPlannedTime(body);
        WorkOrder.Input input = new WorkOrder.Input(
                body.uuid("bus_id"),
                body.optionalUuid("service_schedule_id"),
                body.optionalUuid("mechanic_id"),
                body.choice("work_type", WorkOrder.Type.class),
                body.text("description", 1_000),
                time.startAt(),
                time.endAt());
        body.finish();
        return input;
    }

    public static PlannedTime plannedTime(RequestBody body) {
        PlannedTime time = readPlannedTime(body);
        body.finish();
        return time;
    }

    private static PlannedTime readPlannedTime(RequestBody body) {
        PlannedTime time = new PlannedTime(body.time("planned_start_at"), body.time("planned_end_at"));
        body.require(
                time.startAt() == null || time.endAt() == null || time.endAt().isAfter(time.startAt()),
                "planned_end_at",
                "must be after planned_start_at");
        return time;
    }

    public static PartUsage partUsage(RequestBody body) {
        PartUsage usage = new PartUsage(body.uuid("spare_part_id"), body.integer("quantity", 1, 10_000));
        body.finish();
        return usage;
    }

    public static WorkOrder.Completion completion(RequestBody body) {
        WorkOrder.Completion completion = new WorkOrder.Completion(
                body.integer("odometer_km", 0, BusSanitizer.MAXIMUM_KM),
                body.money("labor_cost"),
                body.optionalText("notes", 1_000));
        body.finish();
        return completion;
    }

    public static String reason(RequestBody body) {
        String reason = body.text("reason", 500);
        body.finish();
        return reason;
    }
}
