package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.UUID;

/** One change of the stock: a positive quantity comes in, a negative one goes out. */
public record SparePartMovement(
        UUID id,
        UUID sparePartId,
        String sparePartName,
        Type movementType,
        int quantity,
        long unitCost,
        UUID workOrderId,
        String note,
        Instant createdAt) {

    public enum Type implements TextValue { PURCHASE, ADJUSTMENT, USAGE, RETURN }

    public record Input(Type movementType, int quantity, long unitCost, UUID workOrderId, String note) {
    }
}
