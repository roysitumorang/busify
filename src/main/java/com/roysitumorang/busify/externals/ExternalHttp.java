package com.roysitumorang.busify.externals;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.roysitumorang.busify.helper.Json;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Sends requests to outside services: a time limit on each, and every failure as {@link ExternalServiceException}. */
public final class ExternalHttp {
    private static final Duration TIMEOUT = Duration.ofSeconds(15);
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private ExternalHttp() {
    }

    public record Answer(int statusCode, String body) {
        /** The body as JSON; an empty object when it isn't JSON. */
        public JsonNode json() {
            try {
                JsonNode node = Json.MAPPER.readTree(body);
                return node == null ? Json.MAPPER.createObjectNode() : node;
            } catch (JsonProcessingException exception) {
                return Json.MAPPER.createObjectNode();
            }
        }
    }

    public static HttpRequest.Builder request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).header("Accept", "application/json");
    }

    /** @param service its name in the error, such as "Kasera Pay" */
    public static Answer send(String service, HttpRequest request) {
        try {
            HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            return new Answer(response.statusCode(), response.body());
        } catch (IOException exception) {
            throw new ExternalServiceException(0, service + " didn't answer: " + exception.getMessage(), exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ExternalServiceException(0, "interrupted while waiting for " + service, exception);
        }
    }
}
