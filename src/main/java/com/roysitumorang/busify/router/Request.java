package com.roysitumorang.busify.router;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.models.CurrentUser;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.TextValue;
import com.sun.net.httpserver.Headers;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/** One HTTP request, already matched to its route and signed in when the route needs it. */
public final class Request {
    private final String id;
    private final Map<String, String> pathParameters;
    private final Map<String, String> queryParameters;
    private final Headers headers;
    private final byte[] body;
    private final CurrentUser currentUser;

    public Request(
            String id,
            Map<String, String> pathParameters,
            Map<String, String> queryParameters,
            Headers headers,
            byte[] body,
            CurrentUser currentUser) {
        this.id = id;
        this.pathParameters = pathParameters;
        this.queryParameters = queryParameters;
        this.headers = headers;
        this.body = body;
        this.currentUser = currentUser;
    }

    public String id() {
        return id;
    }

    /** The signed-in user. Only on routes that aren't {@link Access#PUBLIC}. */
    public CurrentUser currentUser() {
        return Objects.requireNonNull(currentUser, "a public route has no current user");
    }

    /** The {id} of the path. Something that isn't a uuid can't exist, so it answers 404. */
    public UUID pathId(String what) {
        try {
            return UUID.fromString(pathParameters.get("id"));
        } catch (IllegalArgumentException exception) {
            throw ApplicationException.notFound(what);
        }
    }

    public String pathText(String name) {
        return pathParameters.get(name);
    }

    /** The body's exact bytes, for a webhook whose signature is made over them. */
    public byte[] rawBody() {
        return body;
    }

    /** A header, or null. */
    public String header(String name) {
        return headers.getFirst(name);
    }

    public RequestBody body() {
        return RequestBody.parse(body);
    }

    /** A query parameter, or null when it is missing or empty. */
    public String query(String name) {
        String value = queryParameters.get(name);
        return value == null || value.isBlank() ? null : value.strip();
    }

    public UUID queryUuid(String name) {
        return parseQuery(name, "a uuid", UUID::fromString);
    }

    public LocalDate queryDate(String name) {
        return parseQuery(name, "a date such as 2026-12-31", LocalDate::parse);
    }

    public Integer queryInteger(String name) {
        return parseQuery(name, "a whole number", Integer::valueOf);
    }

    public <T extends Enum<T> & TextValue> T queryChoice(String name, Class<T> type) {
        return parseQuery(name, "one of " + TextValue.allValues(type), value -> TextValue.parse(type, value).orElseThrow());
    }

    /** A query parameter that must be there. */
    public <T> T required(String name, T value) {
        if (value == null) {
            throw ApplicationException.invalidRequest(name + ": is required");
        }
        return value;
    }

    /** {@code page} (from 1) and {@code limit} (1 to 100, 10 when missing). */
    public PageRequest page() {
        int page = Optional.ofNullable(queryInteger("page")).orElse(1);
        int limit = Optional.ofNullable(queryInteger("limit")).orElse(PageRequest.DEFAULT_LIMIT);
        if (page < 1 || page > PageRequest.MAXIMUM_PAGE) {
            throw ApplicationException.invalidRequest("page: must be 1 to " + PageRequest.MAXIMUM_PAGE);
        }
        if (limit < 1 || limit > PageRequest.MAXIMUM_LIMIT) {
            throw ApplicationException.invalidRequest("limit: must be 1 to " + PageRequest.MAXIMUM_LIMIT);
        }
        return new PageRequest(page, limit);
    }

    private <T> T parseQuery(String name, String expected, Function<String, T> parser) {
        String value = query(name);
        if (value == null) {
            return null;
        }
        try {
            return parser.apply(value);
        } catch (RuntimeException exception) {
            throw ApplicationException.invalidRequest(name + ": must be " + expected);
        }
    }
}
