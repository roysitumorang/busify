package com.roysitumorang.busify.models;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record Bus(
        UUID id,
        UUID busTypeId,
        String busTypeName,
        String registrationNumber,
        String fleetNumber,
        String brand,
        String chassisNumber,
        String engineNumber,
        int manufactureYear,
        LocalDate purchasedOn,
        Long purchasePrice,
        Status status,
        int odometerKm,
        Instant createdAt,
        Instant updatedAt) {

    /** A bus in the workshop is still active: its work order in the calendar says so. */
    public enum Status implements TextValue { ACTIVE, RETIRED }

    /** {@code odometerKm} counts for a new bus only; later it changes through readings. */
    public record Input(
            UUID busTypeId,
            String registrationNumber,
            String fleetNumber,
            String brand,
            String chassisNumber,
            String engineNumber,
            int manufactureYear,
            LocalDate purchasedOn,
            Long purchasePrice,
            Status status,
            int odometerKm) {
    }

    public record Filter(String keyword, UUID busTypeId, Status status) {
    }
}
