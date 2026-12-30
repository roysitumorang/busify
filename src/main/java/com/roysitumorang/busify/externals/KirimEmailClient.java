package com.roysitumorang.busify.externals;

import com.fasterxml.jackson.databind.JsonNode;
import com.roysitumorang.busify.config.KirimEmailConfig;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Sends emails through kirim.email (https://smtp-docs.kirim.email). */
public final class KirimEmailClient {
    private final KirimEmailConfig config;

    public KirimEmailClient(KirimEmailConfig config) {
        this.config = config;
    }

    public boolean isOn() {
        return config.isOn();
    }

    /** Returns when kirim.email has taken the email; it delivers it a moment later. */
    public void send(String senderName, String recipient, String subject, String text, String html) {
        String boundary = "busify-" + UUID.randomUUID();
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("from", config.from());
        fields.put("from_name", senderName);
        fields.put("to", recipient);
        fields.put("subject", subject);
        fields.put("text", text);
        fields.put("html", html);
        String credentials = config.username() + ":" + config.token();
        HttpRequest request = ExternalHttp.request(
                        config.baseUrl() + "/api/domains/" + config.domain() + "/message")
                .header("Authorization", "Basic "
                        + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8)))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(toMultipart(boundary, fields)))
                .build();
        ExternalHttp.Answer answer = ExternalHttp.send("kirim.email", request);
        if (answer.statusCode() >= 400 || !answer.json().path("success").asBoolean(false)) {
            JsonNode json = answer.json();
            // a refusal that comes with a 200 won't change by asking again
            int statusCode = answer.statusCode() >= 400 ? answer.statusCode() : 422;
            throw new ExternalServiceException(
                    statusCode,
                    "kirim.email " + answer.statusCode() + ": "
                            + json.path("message").asText(json.path("error").asText()),
                    null);
        }
    }

    static byte[] toMultipart(String boundary, Map<String, String> fields) {
        StringBuilder body = new StringBuilder();
        fields.forEach((name, value) -> body
                .append("--").append(boundary).append("\r\n")
                .append("Content-Disposition: form-data; name=\"").append(name).append("\"\r\n\r\n")
                .append(value).append("\r\n"));
        return body.append("--").append(boundary).append("--\r\n").toString().getBytes(StandardCharsets.UTF_8);
    }
}
