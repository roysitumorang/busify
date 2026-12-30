package com.roysitumorang.busify.models;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/** An enum stored and sent as its lowercase name: {@code WorkOrderStatus.IN_PROGRESS} is "in_progress". */
public interface TextValue {
    String name();

    @JsonValue
    default String value() {
        return name().toLowerCase(Locale.ROOT);
    }

    static <T extends Enum<T> & TextValue> Optional<T> parse(Class<T> type, String value) {
        return Arrays.stream(type.getEnumConstants()).filter(item -> item.value().equals(value)).findFirst();
    }

    static <T extends Enum<T> & TextValue> String allValues(Class<T> type) {
        return Arrays.stream(type.getEnumConstants()).map(TextValue::value).collect(Collectors.joining(", "));
    }
}
