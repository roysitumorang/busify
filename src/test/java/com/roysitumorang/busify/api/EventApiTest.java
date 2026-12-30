package com.roysitumorang.busify.api;

import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.models.Event;
import com.roysitumorang.busify.models.EventName;
import com.roysitumorang.busify.repositories.EventRepository;
import com.roysitumorang.busify.services.EventService;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** docs/specs/11-events.md, with the real Kafka and PostgreSQL. */
class EventApiTest extends ApiTest {
    private long count(String sql, Object... parameters) {
        return DATABASE.findExactlyOne(row -> row.number("total"), sql, parameters);
    }

    private long waiting(UUID recordId) {
        return count("SELECT count(*) AS total FROM outbox_events WHERE record_id = $1", recordId);
    }

    @Test
    @DisplayName("EVT-01: an event of a transaction that rolls back never exists")
    void eventsRollBack() {
        UUID recordId = UUID.randomUUID();
        assertThrows(IllegalStateException.class, () -> DATABASE.inTransaction(transaction -> {
            TestServer.APPLICATION.services().events().publish(transaction, EventName.BOOKING_PAID, recordId);
            throw new IllegalStateException("something fails after publishing");
        }));
        assertEquals(0, waiting(recordId));
    }

    @Test
    @DisplayName("EVT-04: a failing event waits longer each time, then goes to the dead topic")
    void failingEventsRetry() {
        // no such booking exists, so its handler fails every time
        UUID recordId = UUID.randomUUID();
        DATABASE.inTransaction(transaction -> {
            TestServer.APPLICATION.services().events().publish(transaction, EventName.BOOKING_PAID, recordId);
            return null;
        });
        for (int attempts = 1; attempts < Event.MAXIMUM_ATTEMPTS; attempts++) {
            int expected = attempts;
            eventually("attempt " + attempts + " failed", () -> count(
                    "SELECT count(*) AS total FROM outbox_events WHERE record_id = $1 AND attempts = $2",
                    recordId, expected) == 1);
            CLOCK.advance(Event.retryDelay(attempts));
        }
        eventually("the outbox is empty: the event is in the dead topic", () -> waiting(recordId) == 0);
        assertEquals(0, count("SELECT count(*) AS total FROM processed_events WHERE event_id = $1", recordId));
    }

    @Test
    @DisplayName("EVT-02: more events than one batch all reach their handler")
    void everyEventArrives() {
        long before = count("SELECT count(*) AS total FROM processed_events");
        DATABASE.inTransaction(transaction -> {
            for (int index = 0; index < 250; index++) {
                // a spare part that doesn't exist: the handler has nothing to do
                TestServer.APPLICATION.services().events()
                        .publish(transaction, EventName.SPARE_PART_LOW, UUID.randomUUID());
            }
            return null;
        });
        eventually("all are handled", () ->
                count("SELECT count(*) AS total FROM processed_events") >= before + 250);
    }

    @Test
    @DisplayName("EVT-03: an event that is delivered twice is handled once")
    void eventsAreHandledOnce() {
        AtomicInteger handled = new AtomicInteger();
        EventService events = new EventService(
                DATABASE, new EventRepository(), new CompanyClock(CLOCK, ZoneOffset.UTC));
        events.on(EventName.BOOKING_PAID, (transaction, event) -> handled.incrementAndGet());
        Event event = new Event(
                UUID.randomUUID(), EventName.BOOKING_PAID.value(), UUID.randomUUID(), 0, null, CLOCK.instant());
        events.handle(event);
        events.handle(event);
        assertEquals(1, handled.get());
    }
}
