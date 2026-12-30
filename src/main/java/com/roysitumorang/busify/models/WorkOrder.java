package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Work on a bus in the workshop. */
public record WorkOrder(
        UUID id,
        long number,
        UUID busId,
        String registrationNumber,
        UUID serviceScheduleId,
        UUID mechanicId,
        Type workType,
        String description,
        Status status,
        Instant plannedStartAt,
        Instant plannedEndAt,
        Instant startedAt,
        Instant completedAt,
        Integer odometerKm,
        long partsCost,
        long laborCost,
        long totalCost,
        String notes,
        Instant createdAt,
        Instant updatedAt) {

    public enum Type implements TextValue { SERVICE, REPAIR }

    /** MNT-03: planned → in_progress → completed; planned or in_progress → cancelled. */
    public enum Status implements TextValue {
        PLANNED, IN_PROGRESS, COMPLETED, CANCELLED;

        public boolean canBecome(Status next) {
            return switch (this) {
                case PLANNED -> next == IN_PROGRESS || next == CANCELLED;
                case IN_PROGRESS -> next == COMPLETED || next == CANCELLED;
                case COMPLETED, CANCELLED -> false;
            };
        }
    }

    public record Input(
            UUID busId,
            UUID serviceScheduleId,
            UUID mechanicId,
            Type workType,
            String description,
            Instant plannedStartAt,
            Instant plannedEndAt) {
    }

    public record Completion(int odometerKm, long laborCost, String notes) {
    }

    public record Filter(UUID busId, Status status) {
    }

    /** One work order with the parts it used. */
    public record Detail(WorkOrder workOrder, List<SparePartMovement> parts) {
    }
}
