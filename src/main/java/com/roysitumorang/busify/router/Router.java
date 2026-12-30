package com.roysitumorang.busify.router;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The table of routes: method, path and who may call it, next to the handler. */
public final class Router {
    @FunctionalInterface
    public interface Handler {
        Response handle(Request request);
    }

    public record Route(String method, String path, Access access, Handler handler) {
        /** Returns the path's parameters when the path fits, such as {id=...} for /v1/buses/{id}. */
        Optional<Map<String, String>> match(String requestPath) {
            String[] expected = path.split("/", -1);
            String[] actual = requestPath.split("/", -1);
            if (expected.length != actual.length) {
                return Optional.empty();
            }
            Map<String, String> parameters = new HashMap<>();
            for (int index = 0; index < expected.length; index++) {
                if (expected[index].startsWith("{")) {
                    parameters.put(expected[index].substring(1, expected[index].length() - 1), actual[index]);
                } else if (!expected[index].equals(actual[index])) {
                    return Optional.empty();
                }
            }
            return Optional.of(parameters);
        }
    }

    public record Match(Route route, Map<String, String> pathParameters) {
    }

    private final List<Route> routes = new ArrayList<>();

    public Router get(String path, Access access, Handler handler) {
        return add("GET", path, access, handler);
    }

    public Router post(String path, Access access, Handler handler) {
        return add("POST", path, access, handler);
    }

    public Router put(String path, Access access, Handler handler) {
        return add("PUT", path, access, handler);
    }

    public Router delete(String path, Access access, Handler handler) {
        return add("DELETE", path, access, handler);
    }

    private Router add(String method, String path, Access access, Handler handler) {
        routes.add(new Route(method, path, access, handler));
        return this;
    }

    public List<Route> routes() {
        return List.copyOf(routes);
    }

    /** The first route that fits, in the order they were added: add /trips/search before /trips/{id}. */
    public Optional<Match> find(String method, String path) {
        for (Route route : routes) {
            if (!route.method().equals(method)) {
                continue;
            }
            Optional<Map<String, String>> parameters = route.match(path);
            if (parameters.isPresent()) {
                return Optional.of(new Match(route, parameters.get()));
            }
        }
        return Optional.empty();
    }
}
