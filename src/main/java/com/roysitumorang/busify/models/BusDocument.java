package com.roysitumorang.busify.models;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A paper a bus needs on the road. A renewal is a new row, so the history stays. */
public record BusDocument(
        UUID id,
        UUID busId,
        String registrationNumber,
        Type documentType,
        String documentNumber,
        LocalDate issuedOn,
        LocalDate expiresOn,
        Instant createdAt,
        Instant updatedAt) {

    public enum Type implements TextValue {
        /** Vehicle registration. */
        STNK,
        /** Periodic roadworthiness test. */
        KIR,
        INSURANCE,
        ROUTE_PERMIT
    }

    /** AST-04: without these three a bus may not leave. */
    public static final List<Type> REQUIRED_FOR_TRIPS = List.of(Type.STNK, Type.KIR, Type.INSURANCE);

    public record Input(Type documentType, String documentNumber, LocalDate issuedOn, LocalDate expiresOn) {
    }

    /**
     * The required documents that aren't valid on {@code date}, given the latest expiry date of each type.
     */
    public static List<Type> missingOn(LocalDate date, Map<Type, LocalDate> latestExpiries) {
        return REQUIRED_FOR_TRIPS.stream()
                .filter(type -> !latestExpiries.containsKey(type) || latestExpiries.get(type).isBefore(date))
                .toList();
    }
}
