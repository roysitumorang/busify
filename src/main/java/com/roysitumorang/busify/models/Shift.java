package com.roysitumorang.busify.models;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

/** Working hours. A shift that ends before it starts ends the next day. */
public record Shift(
        UUID id,
        String name,
        LocalTime startsAt,
        LocalTime endsAt,
        int lateToleranceMinutes,
        Instant createdAt,
        Instant updatedAt) {

    public record Input(String name, LocalTime startsAt, LocalTime endsAt, int lateToleranceMinutes) {
    }

    /**
     * ATT-02: within the tolerance nobody is late; past it the minutes count from the start of the shift.
     *
     * @param startsAt when the shift of that day starts
     */
    public static int lateMinutes(Instant startsAt, int toleranceMinutes, Instant clockInAt) {
        long minutes = Duration.between(startsAt, clockInAt).toMinutes();
        return minutes > toleranceMinutes ? Math.toIntExact(minutes) : 0;
    }

    public static int workedMinutes(Instant clockInAt, Instant clockOutAt) {
        return Math.toIntExact(Duration.between(clockInAt, clockOutAt).toMinutes());
    }
}
