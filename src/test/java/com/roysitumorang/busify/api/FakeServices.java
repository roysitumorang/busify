package com.roysitumorang.busify.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.roysitumorang.busify.cli.KeysCommand;
import com.roysitumorang.busify.helper.Json;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Stands in for Kasera Pay, kirim.email, Google's sign-in and Firebase: remembers what the backend sent, and answers
 * like the real ones do (docs/TESTING.md).
 */
final class FakeServices {
    static final String KASERA_KEY = "kp_test_key";
    static final String WEBHOOK_SECRET = "whsec_test";

    record Received(String path, String authorization, String idempotencyKey, String body) {
    }

    final List<Received> kaseraRequests = new CopyOnWriteArrayList<>();
    final List<Received> emails = new CopyOnWriteArrayList<>();
    final List<Received> pushes = new CopyOnWriteArrayList<>();
    final AtomicInteger signIns = new AtomicInteger();
    /** What GET /v1/transactions/{id} answers. */
    volatile String kaseraStatus = "pending";
    /** The status of the next answers of kirim.email and Firebase. */
    volatile int emailStatus = 202;
    final Set<String> goneInstallations = ConcurrentHashMap.newKeySet();
    final Set<String> brokenInstallations = ConcurrentHashMap.newKeySet();

    private final HttpServer server;
    private final KeyPair serviceAccount = KeysCommand.generate();

    FakeServices() {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        server.createContext("/v1/payment_methods", exchange -> answer(exchange, 200, """
                {"data": [{"code": "qris", "display_name": "QRIS", "type": "qr", "min_amount": 1, "max_amount": 10000000}]}
                """));
        server.createContext("/v1/transactions", this::kasera);
        server.createContext("/api/domains/bus.test/message", exchange -> {
            emails.add(read(exchange));
            answer(exchange, emailStatus, emailStatus < 400
                    ? "{\"success\": true, \"message\": \"dispatched\"}"
                    : "{\"success\": false, \"message\": \"no\"}");
        });
        server.createContext("/token", exchange -> {
            signIns.incrementAndGet();
            answer(exchange, 200, "{\"access_token\": \"google-token\", \"expires_in\": 3600}");
        });
        server.createContext("/v1/projects/bus-test/messages:send", exchange -> {
            Received push = read(exchange);
            pushes.add(push);
            String fid = Json.MAPPER.readTree(push.body()).at("/message/fid").asText();
            int status = goneInstallations.contains(fid) ? 404 : brokenInstallations.contains(fid) ? 503 : 200;
            answer(exchange, status, "{}");
        });
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
    }

    private void kasera(HttpExchange exchange) throws IOException {
        Received request = read(exchange);
        if (exchange.getRequestMethod().equals("GET")) {
            answer(exchange, 200, "{\"id\": \"payreq_1\", \"status\": \"" + kaseraStatus + "\"}");
            return;
        }
        kaseraRequests.add(request);
        JsonNode body = Json.MAPPER.readTree(request.body());
        String id = "payreq_" + body.get("external_id").asText();
        if (body.at("/payment_methods/0").asText().equals("closed_va")) {
            answer(exchange, 422, "{\"error\": {\"code\": \"payment_method_unavailable\", \"message\": \"not enabled\"}}");
            return;
        }
        String payment = body.has("payment_methods")
                ? ", \"payment\": {\"type\": \"qr\", \"qr_string\": \"QRIS-TEXT\", \"display_name\": \"QRIS\"}" : "";
        answer(exchange, 201, "{\"id\": \"" + id + "\", \"status\": \"pending\", \"checkout_url\": \"https://pay.test/p/"
                + id + "\"" + payment + "}");
    }

    String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    /** GOOGLE_APPLICATION_CREDENTIALS */
    String credentials() {
        String key = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder().encodeToString(serviceAccount.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        return Base64.getEncoder().encodeToString(Json.toBytes(Map.of(
                "client_email", "busify@bus-test.iam.gserviceaccount.com",
                "private_key", key,
                "private_key_id", "key-1",
                "token_uri", url() + "/token")));
    }

    private static Received read(HttpExchange exchange) throws IOException {
        return new Received(
                exchange.getRequestURI().getPath(),
                exchange.getRequestHeaders().getFirst("Authorization"),
                exchange.getRequestHeaders().getFirst("Idempotency-Key"),
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
    }

    private static void answer(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
