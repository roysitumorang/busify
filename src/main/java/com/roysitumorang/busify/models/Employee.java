package com.roysitumorang.busify.models;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record Employee(
        UUID id,
        UUID positionId,
        String positionName,
        Position.JobType jobType,
        String employeeNumber,
        String fullName,
        String nationalIdNumber,
        LocalDate birthDate,
        String phone,
        String address,
        LocalDate joinedOn,
        LocalDate leftOn,
        Instant createdAt,
        Instant updatedAt) {

    public record Input(
            UUID positionId,
            String employeeNumber,
            String fullName,
            String nationalIdNumber,
            LocalDate birthDate,
            String phone,
            String address,
            LocalDate joinedOn,
            LocalDate leftOn) {
    }

    public record Filter(String keyword, UUID positionId) {
    }

    /** What ticketing and the workshop see when they assign someone: nothing private. */
    public record Option(UUID id, String employeeNumber, String fullName, Position.JobType jobType) {
    }

    /** From the first to the last working day, both included. */
    public boolean worksOn(LocalDate date) {
        return !date.isBefore(joinedOn) && (leftOn == null || !date.isAfter(leftOn));
    }
}
