package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.UUID;

public record Province(UUID id, String name, Instant createdAt, Instant updatedAt) {
    public record Input(String name) {
    }
}
