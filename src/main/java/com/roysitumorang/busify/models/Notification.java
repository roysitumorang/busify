package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.UUID;

/**
 * A message for everyone with a {@code role}, or for one person ({@code userId}). {@code recordId} is what it is about;
 * {@code kind} says which table.
 */
public record Notification(
        UUID id,
        Role role,
        UUID userId,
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
        SPARE_PART_LOW,
        ONLINE_PAYMENT_RECEIVED,
        REFUND_NEEDED,
        TRIP_ASSIGNED,
        TRIP_CANCELLED,
        LEAVE_REQUESTED,
        LEAVE_DECIDED
    }

    /** @param occasion what makes it the same message as before, such as a due date: the same one is written once */
    public record Input(Role role, UUID userId, Kind kind, String title, String body, UUID recordId, String occasion) {
        public static Input forRole(Role role, Kind kind, String title, String body, UUID recordId, String occasion) {
            return new Input(role, null, kind, title, body, recordId, occasion);
        }

        public static Input forUser(UUID userId, Kind kind, String title, String body, UUID recordId, String occasion) {
            return new Input(null, userId, kind, title, body, recordId, userId + " " + occasion);
        }
    }
}
