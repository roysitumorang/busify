package com.roysitumorang.busify.models;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** The price of a journey on a route with a bus type, for departures from {@code validFrom} to {@code validUntil}. */
public record Fare(
        UUID id,
        UUID routeId,
        UUID busTypeId,
        String busTypeName,
        int fromStop,
        int toStop,
        long price,
        LocalDate validFrom,
        LocalDate validUntil,
        Instant createdAt,
        Instant updatedAt) {

    /** {@code validUntil} null: until further notice. */
    public record Input(
            UUID busTypeId, int fromStop, int toStop, long price, LocalDate validFrom, LocalDate validUntil) {
    }
}
