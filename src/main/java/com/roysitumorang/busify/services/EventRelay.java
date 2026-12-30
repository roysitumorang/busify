package com.roysitumorang.busify.services;

import com.roysitumorang.busify.externals.KafkaTopics;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.helper.Json;
import com.roysitumorang.busify.helper.Log;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.EventRepository;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.serialization.StringSerializer;

/**
 * Sends the events of outbox_events to Kafka. PostgreSQL wakes it up (LISTEN) when one is written; it also looks
 * every few seconds, for retries that are due and for a missed wake-up.
 */
public final class EventRelay implements AutoCloseable {
    private static final int BATCH_SIZE = 100;
    private static final Duration POLL_INTERVAL = Duration.ofSeconds(2);
    private static final Duration PAUSE_AFTER_ERROR = Duration.ofSeconds(1);

    private final Database database;
    private final EventRepository eventRepository;
    private final CompanyClock clock;
    private final String topicPrefix;
    private final KafkaProducer<String, String> producer;
    private final Semaphore wakeUps = new Semaphore(0);
    private volatile boolean isRunning = true;
    private Thread thread;
    private AutoCloseable subscription;

    public EventRelay(
            Database database,
            EventRepository eventRepository,
            CompanyClock clock,
            String brokers,
            String topicPrefix) {
        this.database = database;
        this.eventRepository = eventRepository;
        this.clock = clock;
        this.topicPrefix = topicPrefix;
        this.producer = new KafkaProducer<>(
                Map.of(
                        ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, brokers,
                        ProducerConfig.ACKS_CONFIG, "all",
                        ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true,
                        ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 5_000,
                        ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 15_000,
                        ProducerConfig.MAX_BLOCK_MS_CONFIG, 10_000),
                new StringSerializer(),
                new StringSerializer());
    }

    public void start() {
        subscription = database.listen(EventRepository.CHANNEL, wakeUps::release);
        thread = Thread.ofPlatform().name("event-relay").start(this::run);
    }

    private void run() {
        while (isRunning) {
            try {
                int count = sendBatch();
                if (count < BATCH_SIZE) {
                    wakeUps.tryAcquire(POLL_INTERVAL.toMillis(), TimeUnit.MILLISECONDS);
                    wakeUps.drainPermits();
                }
            } catch (InterruptedException exception) {
                return;
            } catch (RuntimeException exception) {
                Log.error("EventRelay-run", "ErrSendBatch", exception);
                pause();
            }
        }
    }

    /** EVT-02: the rows are deleted only after Kafka has every event; if anything fails, all are sent again. */
    private int sendBatch() {
        return database.inTransaction(transaction -> {
            List<EventRepository.Waiting> batch = eventRepository.lockAvailable(transaction, clock.now(), BATCH_SIZE);
            if (batch.isEmpty()) {
                return 0;
            }
            List<Future<RecordMetadata>> results = new ArrayList<>();
            for (EventRepository.Waiting waiting : batch) {
                String key = waiting.event().recordId().toString();
                String topic = KafkaTopics.fullName(topicPrefix, waiting.topic());
                results.add(producer.send(new ProducerRecord<>(topic, key, Json.toText(waiting.event()))));
            }
            for (Future<RecordMetadata> result : results) {
                waitFor(result);
            }
            eventRepository.delete(transaction, batch.stream().map(waiting -> waiting.event().id()).toList());
            return batch.size();
        });
    }

    private static void waitFor(Future<RecordMetadata> result) {
        try {
            result.get();
        } catch (ExecutionException exception) {
            throw new IllegalStateException("Kafka refused an event", exception.getCause());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while sending events", exception);
        }
    }

    private void pause() {
        try {
            Thread.sleep(PAUSE_AFTER_ERROR);
        } catch (InterruptedException exception) {
            isRunning = false;
        }
    }

    /** Finishes the batch in hand and stops. What is left in the outbox goes out at the next start. */
    @Override
    public void close() throws Exception {
        isRunning = false;
        wakeUps.release();
        if (thread != null) {
            thread.join(Duration.ofSeconds(20));
        }
        if (subscription != null) {
            subscription.close();
        }
        producer.close(Duration.ofSeconds(5));
    }
}
