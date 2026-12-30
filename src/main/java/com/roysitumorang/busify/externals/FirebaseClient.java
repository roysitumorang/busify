package com.roysitumorang.busify.externals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.roysitumorang.busify.config.FirebaseConfig;
import com.roysitumorang.busify.helper.Json;
import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** Sends push notifications through Firebase Cloud Messaging (HTTP v1), to Firebase installation ids. */
public final class FirebaseClient {
    private static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    /** A new access token is asked this long before the old one ends. */
    private static final Duration RENEWAL_MARGIN = Duration.ofMinutes(5);

    private final FirebaseConfig config;
    private final JsonNode account;
    private String accessToken;
    private Instant accessTokenEndsAt = Instant.EPOCH;

    public FirebaseClient(FirebaseConfig config) {
        this.config = config;
        this.account = config.isOn() ? readAccount(config.credentials()) : null;
    }

    private static JsonNode readAccount(String credentials) {
        try {
            JsonNode account = Json.MAPPER.readTree(Base64.getDecoder().decode(credentials.strip()));
            for (String field : List.of("client_email", "private_key", "private_key_id", "token_uri")) {
                if (!account.hasNonNull(field)) {
                    throw new IllegalStateException("env GOOGLE_APPLICATION_CREDENTIALS has no " + field);
                }
            }
            return account;
        } catch (IOException | IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "env GOOGLE_APPLICATION_CREDENTIALS must be the service account's JSON file in base64", exception);
        }
    }

    public boolean isOn() {
        return config.isOn();
    }

    /** Returns false when the installation doesn't exist any more, so that it can be forgotten. */
    public boolean send(String installationId, String title, String body, Map<String, String> data) {
        ObjectNode request = Json.MAPPER.createObjectNode();
        ObjectNode message = request.putObject("message").put("fid", installationId);
        message.putObject("notification").put("title", title).put("body", body);
        ObjectNode values = message.putObject("data");
        data.forEach(values::put);
        ExternalHttp.Answer answer = ExternalHttp.send("Firebase", ExternalHttp.request(
                        config.baseUrl() + "/v1/projects/" + config.projectId() + "/messages:send")
                .header("Authorization", "Bearer " + findAccessToken())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(Json.toBytes(request)))
                .build());
        if (answer.statusCode() == 404) {
            return false;
        }
        if (answer.statusCode() >= 400) {
            throw new ExternalServiceException(
                    answer.statusCode(),
                    "Firebase " + answer.statusCode() + ": " + answer.json().path("error").path("message").asText(),
                    null);
        }
        return true;
    }

    /** Google's access token works for an hour and is shared by all messages until shortly before its end. */
    private synchronized String findAccessToken() {
        // Google checks the real time, so this isn't the company's clock, which tests move
        Instant now = Instant.now();
        if (now.isBefore(accessTokenEndsAt.minus(RENEWAL_MARGIN))) {
            return accessToken;
        }
        String grantType = "urn:ietf:params:oauth:grant-type:jwt-bearer";
        String form = "grant_type=" + URLEncoder.encode(grantType, StandardCharsets.UTF_8)
                + "&assertion=" + createAssertion(now);
        ExternalHttp.Answer answer = ExternalHttp.send("Google", ExternalHttp.request(account.get("token_uri").asText())
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build());
        if (answer.statusCode() != 200) {
            throw new ExternalServiceException(
                    answer.statusCode(),
                    "Google refused the service account: " + answer.json().path("error").asText(),
                    null);
        }
        accessToken = answer.json().path("access_token").asText();
        accessTokenEndsAt = now.plusSeconds(answer.json().path("expires_in").asLong());
        return accessToken;
    }

    /** A JSON web token signed with the service account's key, which Google changes for an access token. */
    private String createAssertion(Instant now) {
        ObjectNode header = Json.MAPPER.createObjectNode()
                .put("alg", "RS256").put("typ", "JWT").put("kid", account.get("private_key_id").asText());
        ObjectNode claims = Json.MAPPER.createObjectNode()
                .put("iss", account.get("client_email").asText())
                .put("scope", SCOPE)
                .put("aud", account.get("token_uri").asText())
                .put("iat", now.getEpochSecond())
                .put("exp", now.plus(Duration.ofMinutes(50)).getEpochSecond());
        String content = ENCODER.encodeToString(Json.toBytes(header)) + "." + ENCODER.encodeToString(Json.toBytes(claims));
        try {
            String key = account.get("private_key").asText().replaceAll("-----[A-Z ]+-----|\\s", "");
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(key))));
            signature.update(content.getBytes(StandardCharsets.US_ASCII));
            return content + "." + ENCODER.encodeToString(signature.sign());
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("the private key of GOOGLE_APPLICATION_CREDENTIALS can't be used", exception);
        }
    }
}
