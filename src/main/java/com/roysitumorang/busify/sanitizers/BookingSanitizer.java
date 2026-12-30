package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.models.Booking;
import com.roysitumorang.busify.models.Payment;
import com.roysitumorang.busify.router.RequestBody;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Reads the bodies of the booking routes. */
public final class BookingSanitizer {
    private static final int MAXIMUM_PASSENGERS = 10;

    private BookingSanitizer() {
    }

    public record Cancellation(String reason, Payment.Method refundMethod) {
    }

    public static Booking.Input booking(RequestBody body) {
        List<Booking.Passenger> passengers = new ArrayList<>();
        for (RequestBody passenger : body.children("passengers", 1, MAXIMUM_PASSENGERS)) {
            String seatNumber = passenger.text("seat_number", 3);
            passengers.add(new Booking.Passenger(
                    seatNumber == null ? null : seatNumber.toUpperCase(Locale.ROOT),
                    passenger.text("name", 100),
                    passenger.optionalText("id_number", 30)));
        }
        // BKG-02
        body.require(
                passengers.stream().map(Booking.Passenger::seatNumber).distinct().count() == passengers.size(),
                "passengers",
                "must each have their own seat");
        Booking.Input input = new Booking.Input(
                body.uuid("trip_id"),
                body.integer("from_stop", 1, 50),
                body.integer("to_stop", 1, 50),
                body.text("contact_name", 100),
                body.text("contact_phone", 30),
                email(body, "contact_email", body.optionalText("contact_email", 254)),
                passengers);
        body.finish();
        return input;
    }

    public static Payment.Input payment(RequestBody body) {
        Payment.Input input = new Payment.Input(
                body.choice("method", Payment.Method.class),
                body.money("amount"),
                body.optionalText("reference", 100));
        requireCounterMethod(body, "method", input.method());
        body.require(
                input.method() != Payment.Method.BANK_TRANSFER || input.reference() != null,
                "reference",
                "is required for a bank_transfer");
        body.finish();
        return input;
    }

    public static Cancellation cancellation(RequestBody body) {
        Cancellation cancellation = new Cancellation(
                body.text("reason", 500), body.choice("refund_method", Payment.Method.class));
        requireCounterMethod(body, "refund_method", cancellation.refundMethod());
        body.finish();
        return cancellation;
    }

    public static String emailAddress(RequestBody body) {
        String address = email(body, "email", body.text("email", 254));
        body.finish();
        return address;
    }

    /** Only the gateway itself says that an online payment came in (PMT-03). */
    private static void requireCounterMethod(RequestBody body, String name, Payment.Method method) {
        body.require(method != Payment.Method.KASERA, name, "must be cash or bank_transfer");
    }

    private static String email(RequestBody body, String name, String address) {
        body.require(
                address == null || address.matches("[^@\\s<>,;:\"]+@[^@\\s<>,;:\"]+\\.[A-Za-z]{2,}"),
                name,
                "must be an email address");
        return address;
    }
}
