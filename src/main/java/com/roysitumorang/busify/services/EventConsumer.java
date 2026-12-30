package com.roysitumorang.busify.services;

import com.roysitumorang.busify.externals.KafkaTopics;
import com.roysitumorang.busify.helper.Json;
import com.roysitumorang.busify.helper.Log;
import com.roysitumorang.busify.models.Event;
import com.roysitumorang.busify.models.EventName;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.apache.kafka.clients.consumer.AcknowledgeType;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaShareConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;

/**
 * Takes events from Kafka in a share group (KIP-932): every server takes events from every partition, and an event is
 * locked to one server until that server acknowledges it.
 */
public final class EventConsumer implements AutoCloseable {
    /** Events handled at once. Each takes a database connection, so keep it well below DB_MAX_CONNECTIONS. */
    private static final int WORKERS = 4;
    private static final Duration POLL_TIMEOUT = Duration.ofSeconds(1);
    private static final Duration PAUSE_AFTER_ERROR = Duration.ofSeconds(1);

    private final EventService eventService;
    private final String brokers;
    private final String topicPrefix;
    private volatile boolean isRunning = true;
    private Thread thread;

    public EventConsumer(EventService eventService, String brokers, String topicPrefix) {
        this.eventService = eventService;
        this.brokers = brokers;
        this.topicPrefix = topicPrefix;
    }

    public void start() {
        // the Kafka consumer belongs to one thread: it is made, used and closed there
        thread = Thread.ofPlatform().name("event-consumer").start(this::run);
    }

    private void run() {
        Map<String, Object> settings = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, brokers,
                ConsumerConfig.GROUP_ID_CONFIG, topicPrefix,
                ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 50,
                "share.acknowledgement.mode", "explicit");
        try (KafkaShareConsumer<String, String> consumer =
                new KafkaShareConsumer<>(settings, new StringDeserializer(), new StringDeserializer());
                ExecutorService workers = Executors.newFixedThreadPool(WORKERS, Thread.ofVirtual().factory())) {
            consumer.subscribe(EventName.topics().stream()
                    .map(topic -> KafkaTopics.fullName(topicPrefix, topic))
                    .toList());
            while (isRunning) {
                try {
                    processAll(consumer, workers, consumer.poll(POLL_TIMEOUT));
                    consumer.commitSync();
                } catch (RuntimeException exception) {
                    Log.error("EventConsumer-run", "ErrPoll", exception);
                    Thread.sleep(PAUSE_AFTER_ERROR);
                }
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Handles a batch, {@link #WORKERS} events at a time, and acknowledges each once it is done. Only this thread
     * touches the consumer, because Kafka's isn't safe to share.
     */
    private void processAll(
            KafkaShareConsumer<String, String> consumer,
            ExecutorService workers,
            ConsumerRecords<String, String> messages) throws InterruptedException {
        Map<ConsumerRecord<String, String>, Future<AcknowledgeType>> results = new LinkedHashMap<>();
        for (ConsumerRecord<String, String> message : messages) {
            results.put(message, workers.submit(() -> process(message)));
        }
        for (Map.Entry<ConsumerRecord<String, String>, Future<AcknowledgeType>> result : results.entrySet()) {
            try {
                consumer.acknowledge(result.getKey(), result.getValue().get());
            } catch (ExecutionException exception) {
                // process answers for every exception; this one is an Error, such as no memory left
                Log.error("EventConsumer-processAll", "ErrGet", exception.getCause());
                consumer.acknowledge(result.getKey(), AcknowledgeType.RELEASE);
            }
        }
    }

    private AcknowledgeType process(ConsumerRecord<String, String> message) {
        Event event;
        try {
            event = Json.fromText(message.value(), Event.class);
        } catch (IllegalArgumentException exception) {
            // nobody can ever read it
            Log.error("EventConsumer-process", "ErrFromText " + message.topic() + "@" + message.offset(), exception);
            return AcknowledgeType.REJECT;
        }
        try {
            eventService.handle(event);
            return AcknowledgeType.ACCEPT;
        } catch (RuntimeException exception) {
            Log.error("EventConsumer-process", "ErrHandle " + event.name() + " " + event.recordId(), exception);
            try {
                eventService.retryLater(event, exception);
                return AcknowledgeType.ACCEPT;
            } catch (RuntimeException databaseError) {
                // the database is away: Kafka gives the event to a server again
                Log.error("EventConsumer-process", "ErrRetryLater", databaseError);
                return AcknowledgeType.RELEASE;
            }
        }
    }

    /** Finishes the events in hand and leaves the group. */
    @Override
    public void close() throws InterruptedException {
        isRunning = false;
        if (thread != null) {
            thread.join(Duration.ofSeconds(20));
        }
    }
}
