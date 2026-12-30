package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.Event;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Tables outbox_events and processed_events. */
public final class EventRepository {
    /** The channel that tells the relays of every server that an event waits. */
    public static final String CHANNEL = "outbox_events";

    public record Waiting(String topic, Event event) {
    }

    public void insert(SqlSession session, String topic, Event event, Instant availableAt) {
        session.execute(
                """
                INSERT INTO outbox_events (id, topic, name, record_id, attempts, last_error, occurred_at, available_at)
                VALUES ($1, $2, $3, $4, $5, $6, $7, $8)""",
                event.id(), topic, event.name(), event.recordId(), event.attempts(), event.lastError(),
                event.occurredAt(), availableAt);
        // delivered when the transaction commits
        session.findAll(row -> true, "SELECT pg_notify($1, '')::text", CHANNEL);
    }

    /** Locks the next events to send. Another server skips them and takes the ones after. */
    public List<Waiting> lockAvailable(SqlSession session, Instant now, int limit) {
        return session.findAll(
                row -> new Waiting(row.text("topic"), new Event(
                        row.uuid("id"),
                        row.text("name"),
                        row.uuid("record_id"),
                        row.integer("attempts"),
                        row.text("last_error"),
                        row.time("occurred_at"))),
                """
                SELECT id, topic, name, record_id, attempts, last_error, occurred_at
                FROM outbox_events
                WHERE available_at <= $1
                ORDER BY available_at, id
                LIMIT $2
                FOR UPDATE SKIP LOCKED""",
                now, limit);
    }

    public void delete(SqlSession session, List<UUID> ids) {
        session.execute("DELETE FROM outbox_events WHERE id = ANY($1)", ids);
    }

    /** Returns false when the event was handled before. */
    public boolean markProcessed(SqlSession session, UUID eventId, Instant now) {
        return session.execute(
                "INSERT INTO processed_events (event_id, processed_at) VALUES ($1, $2) ON CONFLICT DO NOTHING",
                eventId, now) == 1;
    }

    public int deleteProcessedBefore(SqlSession session, Instant time) {
        return session.execute("DELETE FROM processed_events WHERE processed_at < $1", time);
    }
}
