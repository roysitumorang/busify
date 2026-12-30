package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.UUID;

/** Where buses stop: a terminal, a pool or an agent's office. */
public record Terminal(
        UUID id, UUID cityId, String cityName, String name, String address, Instant createdAt, Instant updatedAt) {
    public record Input(UUID cityId, String name, String address) {
    }

    public record Filter(String keyword, UUID cityId) {
    }
}
