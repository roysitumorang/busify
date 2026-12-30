package com.roysitumorang.busify.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.roysitumorang.busify.externals.KaseraClient;
import com.roysitumorang.busify.helper.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** docs/specs/14-online-payments.md, with a stand-in for Kasera Pay. */
class PaymentRequestApiTest extends TicketingApiTest {
    private Answer request(String bookingId, String method) {
        return post(ticketing, "/v1/bookings/" + bookingId + "/payment_requests", body("payment_method", method));
    }

    private static Answer webhook(String type, String externalId, long amount) {
        String body = "{\"id\": \"evt_1\", \"type\": \"" + type + "\", \"data\": {\"payment_request_id\": \"payreq_x\","
                + " \"amount\": " + amount + ", \"external_id\": \"" + externalId
                + "\", \"paid_at\": \"2027-06-02T08:01:00+07:00\"}}";
        String timestamp = String.valueOf(CLOCK.instant().getEpochSecond());
        String signature = KaseraClient.sign(
                FakeServices.WEBHOOK_SECRET, timestamp, body.getBytes(StandardCharsets.UTF_8));
        return postWithHeader("/v1/payments/kasera", body, "Kasera-Signature-V1", "t=" + timestamp + ",v1=" + signature);
    }

    private String statusOfRequest(String bookingId) {
        return get(ticketing, "/v1/bookings/" + bookingId).get("payment_requests").get(0).get("status").asText();
    }

    @Test
    @DisplayName("PMT-01: the payment ends before the hold of the seats does")
    void requestEndsWithTheHold() throws IOException {
        String booking = book(createTrip(createDriver()), "1A", null);
        CLOCK.advance(Duration.ofSeconds(90));
        Answer created = request(booking, "qris").expect(201);
        assertEquals("qr", created.get("payment_type").asText());
        assertEquals("QRIS-TEXT", created.get("payment_code").asText());
        FakeServices.Received sent = TestServer.SERVICES.kaseraRequests.getLast();
        assertEquals("Bearer " + FakeServices.KASERA_KEY, sent.authorization());
        assertEquals(created.id(), sent.idempotencyKey());
        JsonNode body = Json.MAPPER.readTree(sent.body());
        assertEquals(PRICE, body.get("amount").asLong());
        // 30 minutes of hold, a minute and a half gone
        assertEquals(28, body.get("expires_in_minutes").asInt());
        assertEquals("2027-06-04", body.get("delivery_date").asText());
        assertEquals("2027-06-02T01:29:30Z", created.get("expires_at").asText());

        CLOCK.set(TestServer.START.plus(Duration.ofSeconds(29 * 60 + 1)));
        request(booking, null).expect(422, "too little time");
    }

    @Test
    @DisplayName("PMT-02: asking again shows the same payment; another method makes a new one")
    void sameMethodSamePayment() {
        String booking = book(createTrip(createDriver()), "1A", null);
        String first = request(booking, "qris").expect(201).id();
        assertEquals(first, request(booking, "qris").expect(201).id());
        Answer anyMethod = request(booking, null).expect(201);
        assertNotEquals(first, anyMethod.id());
        assertEquals("redirect", anyMethod.get("payment_type").asText());
        assertTrue(anyMethod.get("checkout_url").asText().startsWith("https://pay.test/p/"));
        assertEquals("qris", get(ticketing, "/v1/payment_methods").expect(200).data().get(0).get("code").asText());
    }

    @Test
    @DisplayName("PMT-03: the webhook pays the booking, once, and only with the right amount")
    void webhookPays() {
        String booking = book(createTrip(createDriver()), "1A", null);
        String request = request(booking, "qris").expect(201).id();
        post(ticketing, "/v1/bookings/" + booking + "/pay", body("method", "kasera", "amount", PRICE))
                .expect(400, "must be cash or bank_transfer");
        webhook("payment.paid", request, PRICE - 1).expect(422, "the amount must be 120000");
        assertEquals("held", statusOf(booking));
        webhook("payment.paid", request, PRICE).expect(200);
        webhook("payment.paid", request, PRICE).expect(200);
        webhook("payment.expired", request, PRICE).expect(200);
        Answer paid = get(ticketing, "/v1/bookings/" + booking).expect(200);
        assertEquals("paid", paid.get("booking").get("status").asText());
        assertEquals(1, paid.get("payments").size());
        assertEquals("kasera", paid.get("payments").get(0).get("method").asText());
        assertEquals("paid", paid.get("payment_requests").get(0).get("status").asText());
        assertTrue(get(ticketing, "/v1/notifications?limit=100").raw().contains(
                "Booking " + paid.get("booking").get("code").asText() + " lunas"));
        webhook("payment.paid", UUID.randomUUID().toString(), PRICE).expect(404);
        webhook("test.ping", "", 0).expect(200);
    }

    @Test
    @DisplayName("PMT-04: a webhook without the right signature is refused")
    void webhookNeedsItsSignature() {
        String body = "{\"type\": \"payment.paid\"}";
        post(null, "/v1/payments/kasera", body).expect(401);
        postWithHeader("/v1/payments/kasera", body, "Kasera-Signature-V1", "t=1,v1=00").expect(401);
    }

    @Test
    @DisplayName("PMT-03: a payment that arrives after the hold still counts while the seat is free")
    void latePaymentTakesTheSeatBack() {
        String trip = createTrip(createDriver());
        String booking = book(trip, "1A", null);
        String request = request(booking, "qris").expect(201).id();
        CLOCK.advance(Duration.ofMinutes(31));
        // another booking on the trip ends the hold
        book(trip, "2A", null);
        assertEquals("expired", statusOf(booking));
        webhook("payment.paid", request, PRICE).expect(200);
        assertEquals("paid", statusOf(booking));
        assertFalse(get(ticketing, "/v1/trips/" + trip + "/seats?from_stop=1&to_stop=3")
                .data().get(0).get("is_available").asBoolean());
    }

    @Test
    @DisplayName("PMT-05: money that can't pay anything any more has to go back")
    void moneyThatGoesBack() {
        String trip = createTrip(createDriver());
        String booking = book(trip, "1A", null);
        String request = request(booking, "qris").expect(201).id();
        CLOCK.advance(Duration.ofMinutes(31));
        String next = book(trip, "1A", null);
        webhook("payment.paid", request, PRICE).expect(200);
        assertEquals("expired", statusOf(booking));
        assertEquals("held", statusOf(next));
        assertEquals("refund_needed", statusOfRequest(booking));
        assertTrue(get(ticketing, "/v1/payment_requests?status=refund_needed").expect(200).raw().contains(request));
        assertTrue(get(ticketing, "/v1/notifications?limit=100").raw().contains("Kembalikan uang booking"));

        // the customer pays twice, with two methods
        String first = request(next, "qris").expect(201).id();
        String second = request(next, null).expect(201).id();
        webhook("payment.paid", first, PRICE).expect(200);
        webhook("payment.paid", second, PRICE).expect(200);
        assertEquals("refund_needed", statusOfRequest(next));
        post(ticketing, "/v1/payment_requests/" + first + "/refunded", body("note", "x")).expect(422, "needs no refund");
        post(ticketing, "/v1/payment_requests/" + second + "/refunded", body("note", "transfer BCA 123")).expect(200);
        assertEquals("refunded", statusOfRequest(next));
        webhook("payment.paid", second, PRICE).expect(200);
        assertEquals("refunded", statusOfRequest(next));
    }

    @Test
    @DisplayName("PMT-06: staff can ask the gateway when a webhook got lost")
    void lostWebhook() {
        String booking = book(createTrip(createDriver()), "1A", null);
        String request = request(booking, "qris").expect(201).id();
        assertEquals("pending", post(ticketing, "/v1/payment_requests/" + request + "/check", null)
                .expect(200).get("status").asText());
        TestServer.SERVICES.kaseraStatus = "succeeded";
        assertEquals("paid", post(ticketing, "/v1/payment_requests/" + request + "/check", null)
                .expect(200).get("status").asText());
        assertEquals("paid", statusOf(booking));
    }

    @Test
    @DisplayName("a refusal of the gateway is told, and the booking can still be paid")
    void gatewayRefuses() {
        String booking = book(createTrip(createDriver()), "1A", null);
        request(booking, "closed_va").expect(502, "not enabled");
        assertEquals("failed", statusOfRequest(booking));
        post(ticketing, "/v1/bookings/" + booking + "/pay", body("method", "cash", "amount", PRICE)).expect(200);
        request(booking, "qris").expect(422, "already paid");
    }

    @Test
    @DisplayName("TRP-09: an online payment of a cancelled trip goes back by bank transfer")
    void cancelledTrip() {
        String trip = createTrip(createDriver());
        String booking = book(trip, "1A", null);
        webhook("payment.paid", request(booking, "qris").expect(201).id(), PRICE).expect(200);
        post(ticketing, "/v1/trips/" + trip + "/cancel", body("reason", "longsor")).expect(200);
        JsonNode refund = get(ticketing, "/v1/bookings/" + booking).get("payments").get(1);
        assertEquals("refund", refund.get("kind").asText());
        assertEquals("bank_transfer", refund.get("method").asText());
    }
}
