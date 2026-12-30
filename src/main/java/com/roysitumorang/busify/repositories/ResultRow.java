package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.helper.NanoTime;
import com.roysitumorang.busify.models.TextValue;
import io.vertx.sqlclient.Row;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Reads the columns of one row by name. A null column is null, except where the type is a primitive. */
public final class ResultRow {
    private final Row row;

    ResultRow(Row row) {
        this.row = row;
    }

    public UUID uuid(String column) {
        return row.getUUID(column);
    }

    public String text(String column) {
        return row.getString(column);
    }

    public List<String> texts(String column) {
        return List.of(row.getArrayOfStrings(column));
    }

    public int integer(String column) {
        return row.getInteger(column);
    }

    public Integer optionalInteger(String column) {
        return row.getInteger(column);
    }

    public long number(String column) {
        return row.getLong(column);
    }

    public Long optionalNumber(String column) {
        return row.getLong(column);
    }

    public boolean flag(String column) {
        return row.getBoolean(column);
    }

    public LocalDate date(String column) {
        return row.getLocalDate(column);
    }

    public LocalTime timeOfDay(String column) {
        return row.getLocalTime(column);
    }

    /** A bigint column of nanoseconds since 1970. */
    public Instant time(String column) {
        Long nanos = row.getLong(column);
        return nanos == null ? null : NanoTime.fromNanos(nanos);
    }

    public <T extends Enum<T> & TextValue> T choice(String column, Class<T> type) {
        String value = row.getString(column);
        return value == null ? null : TextValue.parse(type, value)
                .orElseThrow(() -> new IllegalStateException(column + " holds an unknown value: " + value));
    }
}
