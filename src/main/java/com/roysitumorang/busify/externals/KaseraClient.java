package com.roysitumorang.busify.externals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.roysitumorang.busify.config.KaseraConfig;
import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.Json;
import com.roysitumorang.busify.models.PaymentRequest;
import java.io.IOException;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Kasera Pay, the payment gateway (https://pay.kasera.id/docs/api): asks for a payment, and reads the signed webhook
 * that says it was paid. Test keys start with kp_test_.
 */
public final class KaseraClient {
    /** A webhook signed longer ago than this is refused, so that a copied one can't be sent again later. */
    private static final Duration SIGNATURE_TOLERANCE = Duration.ofMinutes(5);
    /** The shortest expiry Kasera takes. */
    public static final int MINIMUM_MINUTES = 1;
    private static final int MAXIMUM_MINUTES = 10_080;

    private final KaseraConfig config;

    public KaseraClient(KaseraConfig config) {
        this.config = config;
    }

    public boolean isOn() {
        return config.isOn();
    }

    /**
     * @param id            ours: comes back in the webhook, and makes a repeated request answer the first payment
     * @param paymentMethod a code of {@link #findPaymentMethods}, or null to let the customer choose on Kasera's page
     * @param serviceDate   when the customer gets what they pay for: the day of departure
     */
    public record Order(
            UUID id,
            String reference,
            long amount,
            String description,
            String paymentMethod,
            int expiresInMinutes,
            String customerName,
            String customerPhone,
            String customerEmail,
            LocalDate serviceDate) {
    }

    /** What Kasera answered: {@code paymentCode} is the QRIS text or the virtual account number. */
    public record Transaction(
            String reference,
            String status,
            PaymentRequest.Type paymentType,
            String paymentCode,
            String bank,
            String checkoutUrl) {
    }

    public record PaymentMethod(String code, String displayName, String type, long minimumAmount, long maximumAmount) {
    }

    /** A webhook's event. {@code type} is "payment.paid", or another one we may ignore. */
    public record Webhook(String type, String externalId, String reference, long amount, Instant paidAt, String note) {
    }

    public List<PaymentMethod> findPaymentMethods() {
        List<PaymentMethod> methods = new ArrayList<>();
        for (JsonNode method : call("GET", "/v1/payment_methods", null, null).path("data")) {
            methods.add(new PaymentMethod(
                    method.path("code").asText(),
                    method.path("display_name").asText(),
                    method.path("type").asText(),
                    method.path("min_amount").asLong(0),
                    method.path("max_amount").asLong(Long.MAX_VALUE)));
        }
        return methods;
    }

    public Transaction create(Order order) {
        ObjectNode body = Json.MAPPER.createObjectNode()
                .put("amount", order.amount())
                .put("description", order.description())
                .put("external_id", order.id().toString())
                .put("merchant_ref", order.reference())
                .put("expires_in_minutes", Math.clamp(order.expiresInMinutes(), MINIMUM_MINUTES, MAXIMUM_MINUTES))
                // Kasera requires these two above Rp1,000,000; staff show the conditions of the trip before asking
                .put("delivery_date", order.serviceDate().toString())
                .put("delivery_terms_shown", true);
        ObjectNode customer = body.putObject("customer")
                .put("name", order.customerName())
                .put("phone", order.customerPhone());
        if (order.customerEmail() != null) {
            customer.put("email", order.customerEmail());
        }
        if (order.paymentMethod() != null) {
            body.putArray("payment_methods").add(order.paymentMethod());
        }
        return readTransaction(call("POST", "/v1/transactions", order.id().toString(), body));
    }

    /** Asks how a payment stands, for when its webhook didn't arrive. */
    public Transaction find(String reference) {
        return readTransaction(call("GET", "/v1/transactions/" + reference, null, null));
    }

    private JsonNode call(String method, String path, String idempotencyKey, JsonNode body) {
        HttpRequest.Builder request = ExternalHttp.request(config.baseUrl() + path)
                .header("Authorization", "Bearer " + config.apiKey())
                .header("Content-Type", "application/json")
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofByteArray(Json.toBytes(body)));
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        ExternalHttp.Answer answer = ExternalHttp.send("Kasera Pay", request.build());
        if (answer.statusCode() >= 400) {
            JsonNode error = answer.json().path("error");
            throw new ExternalServiceException(
                    answer.statusCode(),
                    "Kasera Pay " + answer.statusCode() + " " + error.path("code").asText() + ": "
                            + error.path("message").asText(),
                    null);
        }
        return answer.json();
    }

    static Transaction readTransaction(JsonNode transaction) {
        JsonNode payment = transaction.path("payment");
        String checkoutUrl = textOf(transaction, "checkout_url");
        PaymentRequest.Type type = PaymentRequest.Type.REDIRECT;
        String code = null;
        String bank = textOf(payment, "bank");
        if (payment.path("type").asText().equals("qr") && textOf(payment, "qr_string") != null) {
            type = PaymentRequest.Type.QR;
            code = textOf(payment, "qr_string");
        } else if (payment.path("type").asText().equals("payment_code") && textOf(payment, "payment_code") != null) {
            type = PaymentRequest.Type.PAYMENT_CODE;
            code = textOf(payment, "payment_code");
        } else if (textOf(payment, "redirect_url") != null) {
            checkoutUrl = textOf(payment, "redirect_url");
        }
        return new Transaction(
                textOf(transaction, "id"),
                transaction.path("status").asText(),
                type,
                code,
                bank == null ? textOf(payment, "display_name") : bank,
                checkoutUrl);
    }

    private static String textOf(JsonNode node, String field) {
        String value = node.path(field).asText("");
        return value.isEmpty() || value.equals("null") ? null : value;
    }

    /**
     * PMT-04: reads a webhook that Kasera signed; empty when the signature is missing, wrong or too old.
     *
     * @param signature the header Kasera-Signature-V1: "t=<seconds>,v1=<hex>", with two v1 while a secret is changed
     */
    public Optional<Webhook> readWebhook(byte[] body, String signature, Instant now) {
        if (!isSigned(config.webhookSecret(), body, signature, now)) {
            return Optional.empty();
        }
        JsonNode event;
        try {
            event = Json.MAPPER.readTree(body);
        } catch (IOException exception) {
            throw ApplicationException.invalidRequest("the webhook can't be read");
        }
        JsonNode data = event.path("data");
        String paidAt = textOf(data, "paid_at");
        return Optional.of(new Webhook(
                event.path("type").asText(),
                textOf(data, "external_id"),
                textOf(data, "payment_request_id"),
                data.path("amount").asLong(),
                paidAt == null ? now : OffsetDateTime.parse(paidAt).toInstant(),
                textOf(data, "failure_reason")));
    }

    static boolean isSigned(String secret, byte[] body, String signature, Instant now) {
        if (secret.isEmpty() || signature == null) {
            return false;
        }
        String timestamp = "";
        List<String> candidates = new ArrayList<>();
        for (String part : signature.split(",")) {
            String[] pair = part.strip().split("=", 2);
            if (pair.length == 2 && pair[0].equals("t")) {
                timestamp = pair[1];
            } else if (pair.length == 2 && pair[0].equals("v1")) {
                candidates.add(pair[1]);
            }
        }
        if (!timestamp.matches("\\d{1,12}")) {
            return false;
        }
        Duration age = Duration.between(Instant.ofEpochSecond(Long.parseLong(timestamp)), now).abs();
        if (age.compareTo(SIGNATURE_TOLERANCE) > 0) {
            return false;
        }
        byte[] expected = sign(secret, timestamp, body).getBytes(StandardCharsets.US_ASCII);
        boolean isRight = false;
        for (String candidate : candidates) {
            // compares all of them in the same time, wherever the first difference is
            isRight |= MessageDigest.isEqual(expected, candidate.getBytes(StandardCharsets.UTF_8));
        }
        return isRight;
    }

    /** The hex HMAC-SHA256 of "<timestamp>.<body>". */
    public static String sign(String secret, String timestamp, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((timestamp + ".").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("this JDK has no HmacSHA256", exception);
        }
    }
}
