package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record BusType(
        UUID id,
        String name,
        SeatPlan seatPlan,
        int capacity,
        List<String> facilities,
        Instant createdAt,
        Instant updatedAt) {

    public static final List<String> FACILITIES = List.of(
            "ac", "toilet", "reclining_seat", "leg_rest", "tv", "wifi", "usb_charger", "blanket", "smoking_area");

    public record Input(String name, SeatPlan seatPlan, List<String> facilities) {
    }
}
