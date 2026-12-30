package com.roysitumorang.busify.router;

import com.fasterxml.jackson.databind.JsonNode;
import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.Json;
import com.roysitumorang.busify.models.Money;
import com.roysitumorang.busify.models.TextValue;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Reads the fields of a JSON body. A wrong field doesn't stop the reading: {@link #finish} answers 400 with every
 * problem at once. Until then a wrong field reads as null, 0 or false, so call finish before using the values.
 */
public final class RequestBody {
    private final JsonNode node;
    private final String prefix;
    private final List<String> problems;

    private RequestBody(JsonNode node, String prefix, List<String> problems) {
        this.node = node;
        this.prefix = prefix;
        this.problems = problems;
    }

    public static RequestBody parse(byte[] body) {
        try {
            JsonNode node = Json.MAPPER.readTree(body);
            if (node != null && node.isObject()) {
                return new RequestBody(node, "", new ArrayList<>());
            }
        } catch (IOException exception) {
            // answered below, like a body that isn't an object
        }
        throw ApplicationException.invalidRequest("the body must be a JSON object");
    }

    public String text(String name, int maximumLength) {
        String value = optionalText(name, maximumLength);
        if (value == null) {
            addMissing(name);
        }
        return value;
    }

    public String optionalText(String name, int maximumLength) {
        JsonNode field = node.get(name);
        if (isMissing(field)) {
            return null;
        }
        if (!field.isTextual()) {
            return problem(name, "must be text");
        }
        String value = field.textValue().strip();
        if (value.length() > maximumLength) {
            return problem(name, "must be at most " + maximumLength + " characters");
        }
        if (value.indexOf('\0') >= 0) {
            return problem(name, "has a character that isn't allowed");
        }
        return value.isEmpty() ? null : value;
    }

    public long number(String name, long minimum, long maximum) {
        Long value = optionalNumber(name, minimum, maximum);
        if (value == null) {
            addMissing(name);
            return 0;
        }
        return value;
    }

    public Long optionalNumber(String name, long minimum, long maximum) {
        JsonNode field = node.get(name);
        if (isMissing(field)) {
            return null;
        }
        if (!field.isIntegralNumber() || !field.canConvertToLong()
                || field.longValue() < minimum || field.longValue() > maximum) {
            return problem(name, "must be a whole number from " + minimum + " to " + maximum);
        }
        return field.longValue();
    }

    public int integer(String name, int minimum, int maximum) {
        return (int) number(name, minimum, maximum);
    }

    public Integer optionalInteger(String name, int minimum, int maximum) {
        Long value = optionalNumber(name, minimum, maximum);
        return value == null ? null : value.intValue();
    }

    /** Whole rupiah, 0 or more. */
    public long money(String name) {
        return number(name, 0, Money.MAXIMUM);
    }

    public boolean flag(String name, boolean defaultValue) {
        JsonNode field = node.get(name);
        if (isMissing(field)) {
            return defaultValue;
        }
        if (!field.isBoolean()) {
            problem(name, "must be true or false");
        }
        return field.booleanValue();
    }

    public UUID uuid(String name) {
        return required(name, optionalUuid(name));
    }

    public UUID optionalUuid(String name) {
        return parse(name, "a uuid", UUID::fromString);
    }

    public LocalDate date(String name) {
        return required(name, optionalDate(name));
    }

    public LocalDate optionalDate(String name) {
        return parse(name, "a date such as 2026-12-31", LocalDate::parse);
    }

    public LocalTime timeOfDay(String name) {
        return required(name, parse(name, "a time such as 07:30", LocalTime::parse));
    }

    /** An RFC 3339 time with its offset, such as 2026-12-31T07:30:00+07:00. */
    public Instant time(String name) {
        return required(name, optionalTime(name));
    }

    public Instant optionalTime(String name) {
        return parse(name, "a time such as 2026-12-31T07:30:00+07:00", value -> OffsetDateTime.parse(value).toInstant());
    }

    public <T extends Enum<T> & TextValue> T choice(String name, Class<T> type) {
        return required(name, parse(
                name, "one of " + TextValue.allValues(type), value -> TextValue.parse(type, value).orElseThrow()));
    }

    /** A list of texts; empty when missing. */
    public List<String> texts(String name, int maximumLength) {
        JsonNode field = node.get(name);
        if (isMissing(field)) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        if (field.isArray()) {
            for (JsonNode item : field) {
                if (!item.isTextual() || item.textValue().isBlank() || item.textValue().length() > maximumLength) {
                    problem(name, "must be a list of texts of 1 to " + maximumLength + " characters");
                    return List.of();
                }
                values.add(item.textValue().strip());
            }
        } else {
            problem(name, "must be a list");
        }
        return values;
    }

    /** A list of objects of {@code minimum} to {@code maximum} items, each read like a body. */
    public List<RequestBody> children(String name, int minimum, int maximum) {
        JsonNode field = node.get(name);
        if (isMissing(field) && minimum == 0) {
            return List.of();
        }
        if (isMissing(field) || !field.isArray() || field.size() < minimum || field.size() > maximum) {
            problem(name, "must be a list of " + minimum + " to " + maximum + " items");
            return List.of();
        }
        List<RequestBody> children = new ArrayList<>();
        for (int index = 0; index < field.size(); index++) {
            if (!field.get(index).isObject()) {
                problem(name + "[" + index + "]", "must be an object");
                continue;
            }
            children.add(new RequestBody(field.get(index), prefix + name + "[" + index + "].", problems));
        }
        return children;
    }

    /** Adds a problem that a sanitizer found itself, such as an end before its start. */
    public void require(boolean isRight, String name, String message) {
        if (!isRight) {
            problem(name, message);
        }
    }

    public void finish() {
        if (!problems.isEmpty()) {
            throw ApplicationException.invalidRequest(String.join("; ", problems));
        }
    }

    private <T> T parse(String name, String expected, Function<String, T> parser) {
        String value = optionalText(name, 100);
        if (value == null) {
            return null;
        }
        try {
            return parser.apply(value);
        } catch (RuntimeException exception) {
            return problem(name, "must be " + expected);
        }
    }

    private <T> T required(String name, T value) {
        if (value == null) {
            addMissing(name);
        }
        return value;
    }

    /** "is required", unless the field already has a problem. */
    private void addMissing(String name) {
        if (problems.stream().noneMatch(item -> item.startsWith(prefix + name + ": "))) {
            problem(name, "is required");
        }
    }

    private <T> T problem(String name, String message) {
        problems.add(prefix + name + ": " + message);
        return null;
    }

    private static boolean isMissing(JsonNode field) {
        return field == null || field.isNull();
    }
}
