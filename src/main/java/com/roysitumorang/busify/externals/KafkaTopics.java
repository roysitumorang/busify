package com.roysitumorang.busify.externals;

import com.roysitumorang.busify.models.EventName;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.errors.TopicExistsException;

/** Prepares Kafka at the start of the server. */
public final class KafkaTopics {
    private static final int PARTITIONS = 3;
    private static final int TIMEOUT_SECONDS = 30;

    private KafkaTopics() {
    }

    /** The topic's name in Kafka, such as busify-ticketing. */
    public static String fullName(String prefix, String topic) {
        return prefix + "-" + topic;
    }

    /**
     * Creates the topics that don't exist yet, and lets a new share group start at the oldest event. The share group
     * is called like the prefix.
     */
    public static void prepare(String brokers, short replicationFactor, String prefix) {
        try (Admin admin = Admin.create(Map.of("bootstrap.servers", brokers))) {
            List<NewTopic> topics = Stream.concat(EventName.topics().stream(), Stream.of(EventName.DEAD_TOPIC))
                    .map(name -> new NewTopic(fullName(prefix, name), PARTITIONS, replicationFactor))
                    .toList();
            for (var creation : admin.createTopics(topics).values().entrySet()) {
                try {
                    creation.getValue().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                } catch (ExecutionException exception) {
                    if (!(exception.getCause() instanceof TopicExistsException)) {
                        throw exception;
                    }
                }
            }
            ConfigResource group = new ConfigResource(ConfigResource.Type.GROUP, prefix);
            AlterConfigOp fromTheOldest = new AlterConfigOp(
                    new ConfigEntry("share.auto.offset.reset", "earliest"), AlterConfigOp.OpType.SET);
            admin.incrementalAlterConfigs(Map.of(group, List.of(fromTheOldest)))
                    .all()
                    .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException exception) {
            throw new IllegalStateException("cannot prepare Kafka at " + brokers, exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while preparing Kafka", exception);
        }
    }
}
