package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.models.Event;
import com.roysitumorang.busify.models.EventName;
import com.roysitumorang.busify.models.TextValue;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.EventRepository;
import com.roysitumorang.busify.repositories.SqlSession;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Publishes events and handles them.
 *
 * <p>Publishing only writes a row to outbox_events in the caller's transaction, so an event exists exactly when its
 * change does. {@link EventRelay} sends it to Kafka, {@link EventConsumer} gives it back to {@link #handle}.
 */
public final class EventService {
    @FunctionalInterface
    public interface Handler {
        /** Runs in the transaction that also marks the event as handled. */
        void handle(SqlSession transaction, Event event);
    }

    /** How long handled events are remembered; Kafka keeps its records 7 days. */
    private static final Duration PROCESSED_RETENTION = Duration.ofDays(14);

    private final Database database;
    private final EventRepository eventRepository;
    private final CompanyClock clock;
    private final Map<String, Handler> handlers = new HashMap<>();
    private final Map<String, Consumer<Event>> outsideHandlers = new HashMap<>();

    public EventService(Database database, EventRepository eventRepository, CompanyClock clock) {
        this.database = database;
        this.eventRepository = eventRepository;
        this.clock = clock;
    }

    /** Says what to do when {@code name} arrives. Called while the application is put together. */
    public EventService on(EventName name, Handler handler) {
        handlers.put(name.value(), handler);
        return this;
    }

    /**
     * For an event that calls an outside service. Its handler runs without a transaction, so that a slow service
     * holds no database connection, and must itself know what it already did.
     */
    public EventService onOutside(EventName name, Consumer<Event> handler) {
        outsideHandlers.put(name.value(), handler);
        return this;
    }

    public void publish(SqlSession transaction, EventName name, UUID recordId) {
        Instant now = clock.now();
        Event event = new Event(UUID.randomUUID(), name.value(), recordId, 0, null, now);
        eventRepository.insert(transaction, name.topic(), event, now);
    }

    /** EVT-03: the effect of an event happens once, even when Kafka delivers it twice. */
    public void handle(Event event) {
        Consumer<Event> outsideHandler = outsideHandlers.get(event.name());
        if (outsideHandler != null) {
            outsideHandler.accept(event);
            return;
        }
        Handler handler = handlers.get(event.name());
        if (handler == null) {
            throw new IllegalStateException("no handler for the event " + event.name());
        }
        database.inTransaction(transaction -> {
            if (eventRepository.markProcessed(transaction, event.id(), clock.now())) {
                handler.handle(transaction, event);
            }
            return null;
        });
    }

    /** EVT-04: a failed event waits in the outbox for its next attempt, or goes to the dead topic after the last. */
    public void retryLater(Event event, Throwable cause) {
        Event failed = event.failed(String.valueOf(cause.getMessage()));
        String topic = TextValue.parse(EventName.class, event.name())
                .map(EventName::topic)
                .orElse(EventName.DEAD_TOPIC);
        if (failed.attempts() >= Event.MAXIMUM_ATTEMPTS || topic.equals(EventName.DEAD_TOPIC)) {
            eventRepository.insert(database, EventName.DEAD_TOPIC, failed, clock.now());
            return;
        }
        eventRepository.insert(database, topic, failed, clock.now().plus(Event.retryDelay(failed.attempts())));
    }

    public void deleteOldProcessedEvents() {
        eventRepository.deleteProcessedBefore(database, clock.now().minus(PROCESSED_RETENTION));
    }
}
