package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.UUID;

public record Position(UUID id, String name, JobType jobType, Instant createdAt, Instant updatedAt) {
    /** What people in the position may be assigned to. */
    public enum JobType implements TextValue { DRIVER, CONDUCTOR, MECHANIC, OFFICE }

    public record Input(String name, JobType jobType) {
    }
}
