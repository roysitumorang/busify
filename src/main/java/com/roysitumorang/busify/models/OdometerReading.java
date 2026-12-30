package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.UUID;

public record OdometerReading(UUID id, UUID busId, int readingKm, Source source, UUID createdBy, Instant createdAt) {
    public enum Source implements TextValue { MANUAL, TRIP, WORK_ORDER }
}
