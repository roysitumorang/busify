package com.roysitumorang.busify.api;

import com.roysitumorang.busify.models.Event;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** docs/specs/15-emails.md, with a stand-in for kirim.email. */
class EmailApiTest extends TicketingApiTest {
    private static String address() {
        return "siti" + next() + "@example.com";
    }

    private static List<FakeServices.Received> emailsTo(String address) {
        return TestServer.SERVICES.emails.stream().filter(email -> email.body().contains(address)).toList();
    }

    private String emailStatus(String bookingId) {
        return get(ticketing, "/v1/bookings/" + bookingId).get("emails").get(0).get("status").asText();
    }

    private void pay(String bookingId) {
        post(ticketing, "/v1/bookings/" + bookingId + "/pay", body("method", "cash", "amount", PRICE)).expect(200);
    }

    @Test
    @DisplayName("EML-01: the ticket and the cancellation go to a customer who left an address")
    void ticketAndCancellation() {
        String address = address();
        String trip = createTrip(createDriver());
        String booking = book(trip, "1A", address);
        String silent = book(trip, "1B", null);
        pay(booking);
        pay(silent);
        eventually("the ticket is sent", () -> emailsTo(address).size() == 1);
        FakeServices.Received ticket = emailsTo(address).getFirst();
        assertEquals("Basic " + base64("busify:kirim-token"), ticket.authorization());
        String code = get(ticketing, "/v1/bookings/" + booking).get("booking").get("code").asText();
        assertTrue(ticket.body().contains("Tiket bus Anda, booking " + code));
        assertTrue(ticket.body().contains("Jumat, 4 Juni 2027 pukul 08.00"));
        assertTrue(ticket.body().contains("Siti &lt;b&gt;Aminah&lt;/b&gt;"));
        eventually("the booking shows it", () -> emailStatus(booking).equals("sent"));

        post(ticketing, "/v1/bookings/" + booking + "/cancel", body(
                "reason", "berubah rencana", "refund_method", "cash")).expect(200);
        eventually("the cancellation is sent", () -> emailsTo(address).size() == 2);
        assertTrue(emailsTo(address).getLast().body().contains("Uang yang dikembalikan: Rp120.000."));
        assertEquals(0, get(ticketing, "/v1/bookings/" + silent).get("emails").size());
    }

    @Test
    @DisplayName("EML-01: a payment link goes out when the counter asks for it")
    void paymentLink() {
        String address = address();
        String trip = createTrip(createDriver());
        String booking = book(trip, "1A", address);
        String requests = "/v1/bookings/" + booking + "/payment_requests";
        String link = post(ticketing, requests, body("send_email", true)).expect(201).get("checkout_url").asText();
        eventually("the link is sent", () -> emailsTo(address).size() == 1);
        assertTrue(emailsTo(address).getFirst().body().contains(link));
        post(ticketing, "/v1/bookings/" + book(trip, "1B", null) + "/payment_requests", body("send_email", true))
                .expect(422, "no email address");
    }

    @Test
    @DisplayName("EML-02: a refused email fails at once, one that couldn't be sent is tried again")
    void failures() {
        TestServer.SERVICES.emailStatus = 422;
        String refused = book(createTrip(createDriver()), "1A", address());
        pay(refused);
        eventually("the refusal shows", () -> emailStatus(refused).equals("failed"));

        TestServer.SERVICES.emailStatus = 503;
        String address = address();
        String late = book(createTrip(createDriver()), "1A", address);
        pay(late);
        eventually("the first attempt failed", () -> !emailsTo(address).isEmpty());
        assertEquals("queued", emailStatus(late));
        TestServer.SERVICES.emailStatus = 202;
        CLOCK.advance(Event.retryDelay(1));
        eventually("the second attempt worked", () -> emailStatus(late).equals("sent"));
    }

    @Test
    @DisplayName("EML-03: a ticket is sent again to a corrected address")
    void resend() {
        String booking = book(createTrip(createDriver()), "1A", null);
        String path = "/v1/bookings/" + booking + "/email";
        String address = address();
        post(ticketing, path, body("email", address)).expect(422, "isn't paid");
        pay(booking);
        post(ticketing, path, body("email", "not an address")).expect(400, "must be an email address");
        post(ticketing, path, body("email", address)).expect(200);
        eventually("the ticket is sent", () -> emailsTo(address).size() == 1);
        assertEquals(address,
                get(ticketing, "/v1/bookings/" + booking).get("booking").get("contact_email").asText());
    }
}
