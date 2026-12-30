package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.UUID;

public record City(UUID id, UUID provinceId, String provinceName, String name, Instant createdAt, Instant updatedAt) {
    public record Input(UUID provinceId, String name) {
    }

    public record Filter(String keyword, UUID provinceId) {
    }
}
