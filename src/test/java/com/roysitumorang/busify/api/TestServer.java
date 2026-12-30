package com.roysitumorang.busify.api;

import com.roysitumorang.busify.cli.KeysCommand;
import com.roysitumorang.busify.config.ApplicationConfig;
import com.roysitumorang.busify.config.Environment;
import com.roysitumorang.busify.helper.Log;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.User;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.router.Application;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.KeyPair;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;

/**
 * One server for all API tests, on an empty test database and a real Kafka:
 * TEST_DB_URL (its schema public is dropped!) and TEST_KAFKA_BROKERS.
 */
final class TestServer {
    /** Wednesday 2 June 2027, 08:00 in Jakarta: every test class starts at this time. */
    static final Instant START = Instant.parse("2027-06-02T01:00:00Z");
    static final TestClock CLOCK = new TestClock(START);
    static final FakeServices SERVICES = new FakeServices();
    static final Application APPLICATION = start();
    static final Database DATABASE = new Database(databaseUrl(), 3);

    private TestServer() {
    }

    static String databaseUrl() {
        String url = Objects.requireNonNullElse(
                System.getenv("TEST_DB_URL"), "postgresql://busify:busify@localhost:5432/busify_test");
        if (!url.contains("test")) {
            throw new IllegalStateException("TEST_DB_URL must name a test database, because it is emptied: " + url);
        }
        return url;
    }

    private static Application start() {
        Log.configure();
        try (Database database = new Database(databaseUrl(), 2)) {
            database.run("DROP SCHEMA public CASCADE; CREATE SCHEMA public", null);
        }
        KeyPair keys = KeysCommand.generate();
        Environment environment = new Environment(Map.ofEntries(
                Map.entry("PORT", "0"),
                Map.entry("DB_URL", databaseUrl()),
                Map.entry("KAFKA_BROKERS", Objects.requireNonNullElse(System.getenv("TEST_KAFKA_BROKERS"), "localhost:9092")),
                Map.entry("KAFKA_PREFIX", "busify-test-" + System.currentTimeMillis()),
                Map.entry("RSA_PRIVATE_KEY", Base64.getEncoder().encodeToString(keys.getPrivate().getEncoded())),
                Map.entry("RSA_PUBLIC_KEY", Base64.getEncoder().encodeToString(keys.getPublic().getEncoded())),
                Map.entry("ACCESS_TOKEN_AGE_MINUTES", "43200"),
                Map.entry("LOGIN_MAX_FAILED_ATTEMPTS", "3"),
                Map.entry("CORS_ORIGINS", "http://other.test, http://app.test"),
                Map.entry("KASERA_PAY_BASE_URL", SERVICES.url()),
                Map.entry("KASERA_PAY_KEY", FakeServices.KASERA_KEY),
                Map.entry("KASERA_PAY_WEBHOOK_SECRET", FakeServices.WEBHOOK_SECRET),
                Map.entry("KIRIM_EMAIL_BASE_URL", SERVICES.url()),
                Map.entry("KIRIM_EMAIL_USERNAME", "busify"),
                Map.entry("KIRIM_EMAIL_TOKEN", "kirim-token"),
                Map.entry("KIRIM_EMAIL_DOMAIN", "bus.test"),
                Map.entry("KIRIM_EMAIL_FROM", "tiket@bus.test"),
                Map.entry("FIREBASE_BASE_URL", SERVICES.url()),
                Map.entry("FIREBASE_PROJECT_ID", "bus-test"),
                Map.entry("GOOGLE_APPLICATION_CREDENTIALS", SERVICES.credentials())));
        try {
            Application application = new Application(ApplicationConfig.from(environment), CLOCK);
            application.start();
            application.services().users().create(
                    new User.Input("owner", "The Owner", Role.OWNER, null, "owner-password"), null);
            return application;
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
