package com.roysitumorang.busify.models;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Something that happened to a record. It carries the record's id only: the consumer reads the record itself.
 *
 * @param attempts how many times a consumer already failed on it
 */
public record Event(UUID id, String name, UUID recordId, int attempts, String lastError, Instant occurredAt) {
    /** After this many failed attempts an event goes to the dead topic. */
    public static final int MAXIMUM_ATTEMPTS = 5;

    /** The wait before the next attempt: 10 s, 40 s, 1 min 30 s, 2 min 40 s, like laukpauk's jobs. */
    public static Duration retryDelay(int failedAttempts) {
        return Duration.ofSeconds(10L * failedAttempts * failedAttempts);
    }

    public Event failed(String error) {
        return new Event(id, name, recordId, attempts + 1, error, occurredAt);
    }
}
