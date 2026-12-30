package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.UUID;

public record SparePart(
        UUID id,
        String sku,
        String name,
        String unit,
        int stockQuantity,
        int minimumQuantity,
        long averageCost,
        Instant createdAt,
        Instant updatedAt) {

    public record Input(String sku, String name, String unit, int minimumQuantity) {
    }

    /**
     * MNT-08: the moving average: 10 in stock at 1,000 and 10 bought at 2,000 make 20 at 1,500.
     */
    public long averageCostAfterPurchase(int quantity, long unitCost) {
        long value = Math.addExact(
                Math.multiplyExact(averageCost, (long) stockQuantity), Math.multiplyExact(unitCost, (long) quantity));
        return Money.proportion(value, 1, stockQuantity + (long) quantity);
    }

    /** MNT-09: true when taking {@code quantity} brings the stock from enough to below the minimum. */
    public boolean fallsBelowMinimum(int quantity) {
        return stockQuantity >= minimumQuantity && stockQuantity - quantity < minimumQuantity;
    }
}
