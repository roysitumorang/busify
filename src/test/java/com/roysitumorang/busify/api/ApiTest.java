package com.roysitumorang.busify.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.roysitumorang.busify.helper.Json;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.repositories.Database;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInstance;

/**
 * The base of the API tests: they call the running server over HTTP like a client does, and look at the answers.
 */
@Tag("api")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class ApiTest {
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    protected static final TestClock CLOCK = TestServer.CLOCK;
    protected static final Database DATABASE = TestServer.DATABASE;

    protected String owner;

    @BeforeAll
    void signInOwner() {
        CLOCK.set(TestServer.START);
        owner = signIn("owner", "owner-password");
    }

    /** An answer: its status, its message and its data. */
    protected record Answer(int status, String message, JsonNode data, String raw) {
        /** Fails unless the status is {@code expected}; the message says what the server answered. */
        Answer expect(int expected) {
            if (status != expected) {
                throw new AssertionError("expected " + expected + " but got " + status + ": " + raw);
            }
            return this;
        }

        Answer expect(int expected, String expectedMessage) {
            expect(expected);
            if (!message.contains(expectedMessage)) {
                throw new AssertionError("expected \"" + expectedMessage + "\" in: " + message);
            }
            return this;
        }

        String id() {
            return data.get("id").asText();
        }

        JsonNode get(String name) {
            return data.get(name);
        }

        JsonNode rows() {
            return data.get("rows");
        }
    }

    protected static Answer get(String token, String path) {
        return send(token, "GET", path, null);
    }

    protected static Answer post(String token, String path, Object body) {
        return send(token, "POST", path, body);
    }

    protected static Answer put(String token, String path, Object body) {
        return send(token, "PUT", path, body);
    }

    protected static Answer delete(String token, String path) {
        return send(token, "DELETE", path, null);
    }

    protected static Answer postWithHeader(String path, String body, String name, String value) {
        return send(null, "POST", path, body, name, value);
    }

    private static Answer send(String token, String method, String path, Object body, String... header) {
        HttpRequest.Builder request = HttpRequest.newBuilder(
                URI.create("http://localhost:" + TestServer.APPLICATION.port() + path));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (header.length > 0) {
            request.header(header[0], header[1]);
        }
        request.method(method, body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body instanceof String text ? text : Json.toText(body)));
        try {
            HttpResponse<String> response = CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
            if (response.body().isEmpty()) {
                return new Answer(response.statusCode(), "", null, "");
            }
            JsonNode envelope = Json.MAPPER.readTree(response.body());
            return new Answer(
                    response.statusCode(), envelope.get("message").asText(), envelope.get("data"), response.body());
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        } catch (InterruptedException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** A JSON object from names and values: {@code body("name", "Medan", "province_id", id)}. */
    protected static Map<String, Object> body(Object... namesAndValues) {
        Map<String, Object> body = new LinkedHashMap<>();
        for (int index = 0; index < namesAndValues.length; index += 2) {
            body.put((String) namesAndValues[index], namesAndValues[index + 1]);
        }
        return body;
    }

    /** The same body with some fields changed. */
    protected static Map<String, Object> with(Map<String, Object> body, Object... namesAndValues) {
        Map<String, Object> changed = new LinkedHashMap<>(body);
        changed.putAll(body(namesAndValues));
        return changed;
    }

    /** A number no other test uses, for names that must be unique. */
    protected static int next() {
        return SEQUENCE.incrementAndGet();
    }

    protected static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    protected static String signIn(String username, String password) {
        return post(null, "/v1/users/sign_in", body("username", username, "password", base64(password)))
                .expect(200).get("id_token").asText();
    }

    /** Makes an account with the role and signs it in; {@code employeeId} may be null. */
    protected String signInAs(Role role, String employeeId) {
        String username = role.value() + next();
        post(owner, "/v1/users", body(
                "username", username,
                "full_name", "Test " + username,
                "role", role.value(),
                "employee_id", employeeId,
                "password", base64("secret-password"))).expect(201);
        return signIn(username, "secret-password");
    }

    /** Waits until {@code condition} holds: events arrive through Kafka a moment later. */
    protected static void eventually(String what, Supplier<Boolean> condition) {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!condition.get()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("still not after 30 seconds: " + what);
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException exception) {
                throw new IllegalStateException(exception);
            }
        }
    }
}
