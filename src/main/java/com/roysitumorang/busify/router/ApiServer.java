package com.roysitumorang.busify.router;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.Json;
import com.roysitumorang.busify.helper.Log;
import com.roysitumorang.busify.models.CurrentUser;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * The HTTP server, on the JDK's own. For each request: find the route, sign the user in, check the role, call the
 * handler, and put the answer or the error in the envelope. Each request has its own virtual thread.
 */
public final class ApiServer {
    private static final int MAXIMUM_BODY_BYTES = 1_048_576;
    private static final Pattern REQUEST_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private final HttpServer server;
    private final Router router;
    private final Function<String, CurrentUser> authenticator;
    private final List<String> corsOrigins;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    /**
     * @param authenticator turns the Authorization header (or null) into the user, or throws 401
     * @param corsOrigins   the web apps that may call the API from a browser, such as https://app.example.com
     */
    public ApiServer(int port, Router router, Function<String, CurrentUser> authenticator, List<String> corsOrigins)
            throws IOException {
        this.router = router;
        this.authenticator = authenticator;
        this.corsOrigins = corsOrigins;
        this.server = HttpServer.create(new InetSocketAddress(port), 0);
        this.server.createContext("/", this::serve);
        this.server.setExecutor(executor);
    }

    public void start() {
        server.start();
        Log.info("ApiServer-start", "listening on port " + port());
    }

    public int port() {
        return server.getAddress().getPort();
    }

    /** Takes no new request, and waits up to {@code timeout} for the running ones. */
    public void stop(Duration timeout) {
        server.stop((int) timeout.toSeconds());
        executor.close();
    }

    private void serve(HttpExchange exchange) {
        long startedAt = System.nanoTime();
        String requestId = readRequestId(exchange);
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        try (exchange) {
            boolean isAllowedOrigin = allowOrigin(exchange);
            // the browser asks first whether the web app may send its request
            if (method.equals("OPTIONS") && isAllowedOrigin) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            Response response = answer(exchange, requestId, method, path);
            Duration latency = Duration.ofNanos(System.nanoTime() - startedAt);
            Log.info("ApiServer-serve", requestId + " " + method + " " + path + " "
                    + response.statusCode() + " " + latency.toMillis() + "ms");
            send(exchange, requestId, response, latency);
        } catch (IOException exception) {
            // the client went away before the answer
            Log.warning("ApiServer-serve", "ErrSend", requestId + " " + exception.getMessage());
        }
    }

    /** Tells the browser that the web app at this origin may read the answer. Other origins get no such header. */
    private boolean allowOrigin(HttpExchange exchange) {
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin == null) {
            return false;
        }
        Headers headers = exchange.getResponseHeaders();
        // a cache must not give one origin's answer to another
        headers.set("Vary", "Origin");
        if (!corsOrigins.contains(origin)) {
            return false;
        }
        headers.set("Access-Control-Allow-Origin", origin);
        headers.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE");
        headers.set("Access-Control-Allow-Headers", "Authorization, Content-Type, X-Request-Id");
        headers.set("Access-Control-Expose-Headers", "X-Request-Id");
        headers.set("Access-Control-Max-Age", "600");
        return true;
    }

    private Response answer(HttpExchange exchange, String requestId, String method, String path) {
        try {
            Router.Match match = router.find(method, path)
                    .orElseThrow(() -> ApplicationException.notFound("route " + method + " " + path));
            Access access = match.route().access();
            CurrentUser currentUser = null;
            if (!access.isPublic()) {
                currentUser = authenticator.apply(exchange.getRequestHeaders().getFirst("Authorization"));
                if (!access.allows(currentUser.role())) {
                    throw ApplicationException.forbidden("your role may not do this");
                }
            }
            byte[] body = exchange.getRequestBody().readNBytes(MAXIMUM_BODY_BYTES + 1);
            if (body.length > MAXIMUM_BODY_BYTES) {
                throw ApplicationException.invalidRequest("the body must be at most 1 MiB");
            }
            Request request = new Request(
                    requestId,
                    match.pathParameters(),
                    parseQuery(exchange.getRequestURI().getRawQuery()),
                    exchange.getRequestHeaders(),
                    body,
                    currentUser);
            return match.route().handler().handle(request);
        } catch (ApplicationException exception) {
            return new Response(exception.statusCode(), exception.getMessage(), null);
        } catch (Exception exception) {
            Log.error("ApiServer-answer", "ErrHandle " + requestId, exception);
            return new Response(500, "something went wrong, please report the request_id", null);
        }
    }

    private static void send(HttpExchange exchange, String requestId, Response response, Duration latency)
            throws IOException {
        exchange.getResponseHeaders().set("X-Request-Id", requestId);
        if (response.statusCode() == 204) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }
        byte[] body = Json.toBytes(new Envelope(
                requestId,
                exchange.getRequestMethod() + " " + exchange.getRequestURI(),
                response.statusCode(),
                reason(response.statusCode()),
                response.message(),
                Instant.now(),
                latency.toMillis() + "ms",
                response.data()));
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(response.statusCode(), body.length);
        exchange.getResponseBody().write(body);
    }

    /** The caller's X-Request-Id, when it is safe to log; else a new one. */
    private static String readRequestId(HttpExchange exchange) {
        String value = exchange.getRequestHeaders().getFirst("X-Request-Id");
        return value != null && REQUEST_ID.matcher(value).matches() ? value : UUID.randomUUID().toString();
    }

    static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> parameters = new HashMap<>();
        if (rawQuery == null) {
            return parameters;
        }
        for (String pair : rawQuery.split("&")) {
            int separator = pair.indexOf('=');
            try {
                String name = separator < 0 ? pair : pair.substring(0, separator);
                String value = separator < 0 ? "" : pair.substring(separator + 1);
                parameters.put(
                        URLDecoder.decode(name, StandardCharsets.UTF_8),
                        URLDecoder.decode(value, StandardCharsets.UTF_8));
            } catch (IllegalArgumentException exception) {
                throw ApplicationException.invalidRequest("the query string can't be read");
            }
        }
        return parameters;
    }

    private static String reason(int statusCode) {
        return switch (statusCode) {
            case 200 -> "OK";
            case 201 -> "Created";
            case 400 -> "Bad Request";
            case 401 -> "Unauthorized";
            case 403 -> "Forbidden";
            case 404 -> "Not Found";
            case 422 -> "Unprocessable Entity";
            case 502 -> "Bad Gateway";
            default -> "Internal Server Error";
        };
    }
}
