package com.roysitumorang.busify.models;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A regular service of a bus: every {@code intervalKm} or {@code intervalDays}, whichever comes first. */
public record ServiceSchedule(
        UUID id,
        UUID busId,
        String registrationNumber,
        String name,
        Integer intervalKm,
        Integer intervalDays,
        int lastServiceKm,
        LocalDate lastServiceOn,
        Integer nextServiceKm,
        LocalDate nextServiceOn,
        int odometerKm,
        Instant createdAt,
        Instant updatedAt) {

    public enum Due implements TextValue { NOT_DUE, DUE_SOON, OVERDUE }

    public record Input(
            String name, Integer intervalKm, Integer intervalDays, int lastServiceKm, LocalDate lastServiceOn) {
    }

    /** MNT-01: due by distance or by date, whichever comes first; "soon" is as far ahead as the settings say. */
    public Due dueOn(LocalDate today, int reminderKm, int reminderDays) {
        boolean isOverdue = (nextServiceKm != null && odometerKm >= nextServiceKm)
                || (nextServiceOn != null && !today.isBefore(nextServiceOn));
        if (isOverdue) {
            return Due.OVERDUE;
        }
        boolean isSoon = (nextServiceKm != null && odometerKm >= nextServiceKm - reminderKm)
                || (nextServiceOn != null && !today.isBefore(nextServiceOn.minusDays(reminderDays)));
        return isSoon ? Due.DUE_SOON : Due.NOT_DUE;
    }
}
