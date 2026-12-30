package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.UUID;

/** A message for everyone with a role. {@code recordId} is what it is about; {@code kind} says which table. */
public record Notification(
        UUID id,
        Role role,
        Kind kind,
        String title,
        String body,
        UUID recordId,
        Instant createdAt,
        UUID readBy,
        Instant readAt) {

    public enum Kind implements TextValue {
        BUS_DOCUMENT_EXPIRING,
        DRIVING_LICENCE_EXPIRING,
        SERVICE_DUE,
        SPARE_PART_LOW
    }

    /** @param occasion the due date or number it warns about: the same warning is written once */
    public record Input(Role role, Kind kind, String title, String body, UUID recordId, String occasion) {
    }
}
