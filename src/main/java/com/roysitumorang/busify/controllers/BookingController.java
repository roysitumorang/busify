package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.models.Booking;
import com.roysitumorang.busify.models.Payment;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.sanitizers.BookingSanitizer;
import com.roysitumorang.busify.services.BookingService;
import com.roysitumorang.busify.services.EmailService;
import java.util.Locale;

/** The counter: bookings, payments, cancellations; and boarding by the crew. */
public final class BookingController implements Controller {
    private static final Access STAFF = Access.only(Role.TICKETING);
    private static final int MINIMUM_NAME_LENGTH = 3;

    private final BookingService bookingService;
    private final EmailService emailService;

    public BookingController(BookingService bookingService, EmailService emailService) {
        this.bookingService = bookingService;
        this.emailService = emailService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/bookings", STAFF, this::index)
                .post("/v1/bookings", STAFF, this::create)
                .get("/v1/bookings/{id}", STAFF, this::show)
                .post("/v1/bookings/{id}/pay", STAFF, this::pay)
                .post("/v1/bookings/{id}/cancel", STAFF, this::cancel)
                .post("/v1/bookings/{id}/email", STAFF, this::resendTicket)
                .post("/v1/tickets/{id}/board", Access.only(Role.TICKETING, Role.DRIVER), this::board);
    }

    private Response index(Request request) {
        String code = request.query("code");
        String contactName = request.query("q");
        // BKG-11
        if (contactName != null && contactName.length() < MINIMUM_NAME_LENGTH) {
            throw ApplicationException.invalidRequest("q: must be at least " + MINIMUM_NAME_LENGTH + " characters");
        }
        Booking.Filter filter = new Booking.Filter(
                request.queryUuid("trip_id"),
                request.queryChoice("status", Booking.Status.class),
                code == null ? null : code.toUpperCase(Locale.ROOT),
                contactName);
        return Response.ok(bookingService.findBookings(filter, request.page()));
    }

    private Response create(Request request) {
        Booking.Input input = BookingSanitizer.booking(request.body());
        return Response.created("seats held", bookingService.create(input, request.currentUser().id()));
    }

    private Response show(Request request) {
        return Response.ok(bookingService.findBooking(request.pathId("booking")));
    }

    private Response pay(Request request) {
        Payment.Input payment = BookingSanitizer.payment(request.body());
        return Response.ok(
                "booking paid", bookingService.pay(request.pathId("booking"), payment, request.currentUser().id()));
    }

    private Response cancel(Request request) {
        BookingSanitizer.Cancellation input = BookingSanitizer.cancellation(request.body());
        return Response.ok("booking cancelled", bookingService.cancel(
                request.pathId("booking"), input.reason(), input.refundMethod(), request.currentUser().id()));
    }

    private Response resendTicket(Request request) {
        String address = BookingSanitizer.emailAddress(request.body());
        emailService.resendTicket(request.pathId("booking"), address, request.currentUser().id());
        return Response.ok("ticket sent", null);
    }

    private Response board(Request request) {
        return Response.ok("on board", bookingService.board(request.pathId("ticket"), request.currentUser()));
    }
}
