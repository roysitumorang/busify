package com.roysitumorang.busify.models;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record DrivingLicence(
        UUID id,
        UUID employeeId,
        String employeeName,
        LicenceClass licenceClass,
        String licenceNumber,
        LocalDate expiresOn,
        Instant createdAt,
        Instant updatedAt) {

    /** Indonesian driving licences (SIM); "umum" is for carrying the public. */
    public enum LicenceClass implements TextValue {
        A, A_UMUM, B1, B1_UMUM, B2, B2_UMUM;

        /** HR-05: a public bus needs B1 Umum, and B2 Umum includes it. */
        public boolean allowsBus() {
            return this == B1_UMUM || this == B2_UMUM;
        }
    }

    public record Input(LicenceClass licenceClass, String licenceNumber, LocalDate expiresOn) {
    }

    /** HR-05: true when one of the licences allows a bus and is still valid on {@code date}. */
    public static boolean allowBusOn(LocalDate date, List<DrivingLicence> licences) {
        return licences.stream().anyMatch(
                licence -> licence.licenceClass().allowsBus() && !licence.expiresOn().isBefore(date));
    }
}
