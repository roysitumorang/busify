package com.roysitumorang.busify.router;

/** What a handler answers: the status, a short message and the data. {@link ApiServer} adds the envelope. */
public record Response(int statusCode, String message, Object data) {
    public static Response ok(Object data) {
        return new Response(200, "", data);
    }

    public static Response ok(String message, Object data) {
        return new Response(200, message, data);
    }

    public static Response created(String message, Object data) {
        return new Response(201, message, data);
    }

    public static Response noContent() {
        return new Response(204, "", null);
    }
}
