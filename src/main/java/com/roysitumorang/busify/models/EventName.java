package com.roysitumorang.busify.models;

import java.util.Arrays;
import java.util.List;

/**
 * Everything that is told through Kafka, with the topic it goes to; env KAFKA_PREFIX comes in front of the topic.
 * docs/specs/11-events.md says who listens.
 */
public enum EventName implements TextValue {
    BOOKING_PAID("booking.paid", "ticketing"),
    BOOKING_CANCELLED("booking.cancelled", "ticketing"),
    TRIP_ARRIVED("trip.arrived", "ticketing"),
    WORK_ORDER_COMPLETED("work_order.completed", "assets"),
    SPARE_PART_LOW("spare_part.low", "assets"),
    EMAIL_REQUESTED("email.requested", "messages"),
    NOTIFICATION_CREATED("notification.created", "messages");

    /** Where an event goes after its last failed attempt, for a person to look at. */
    public static final String DEAD_TOPIC = "dead";

    private final String text;
    private final String topic;

    EventName(String text, String topic) {
        this.text = text;
        this.topic = topic;
    }

    @Override
    public String value() {
        return text;
    }

    public String topic() {
        return topic;
    }

    public static List<String> topics() {
        return Arrays.stream(values()).map(EventName::topic).distinct().toList();
    }
}
