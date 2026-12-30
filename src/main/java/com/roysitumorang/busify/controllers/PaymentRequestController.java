package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.models.PaymentRequest;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.sanitizers.PaymentRequestSanitizer;
import com.roysitumorang.busify.services.PaymentRequestService;

/** Online payments: asked at the counter, confirmed by the payment gateway. */
public final class PaymentRequestController implements Controller {
    private static final Access STAFF = Access.only(Role.TICKETING);

    private final PaymentRequestService paymentRequestService;

    public PaymentRequestController(PaymentRequestService paymentRequestService) {
        this.paymentRequestService = paymentRequestService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/payment_methods", STAFF, this::indexMethods)
                .post("/v1/bookings/{id}/payment_requests", STAFF, this::create)
                .get("/v1/payment_requests", STAFF, this::index)
                .post("/v1/payment_requests/{id}/check", STAFF, this::check)
                .post("/v1/payment_requests/{id}/refunded", STAFF, this::markRefunded)
                .post("/v1/payments/kasera", Access.PUBLIC, this::receiveWebhook);
    }

    private Response indexMethods(Request request) {
        return Response.ok(paymentRequestService.findPaymentMethods());
    }

    private Response create(Request request) {
        PaymentRequest.Input input = PaymentRequestSanitizer.paymentRequest(request.body());
        return Response.created(
                "payment requested",
                paymentRequestService.create(request.pathId("booking"), input, request.currentUser().id()));
    }

    private Response index(Request request) {
        PaymentRequest.Status status = request.queryChoice("status", PaymentRequest.Status.class);
        return Response.ok(paymentRequestService.findPaymentRequests(status, request.page()));
    }

    private Response check(Request request) {
        return Response.ok(paymentRequestService.check(request.pathId("payment request")));
    }

    private Response markRefunded(Request request) {
        String note = PaymentRequestSanitizer.refundNote(request.body());
        return Response.ok("refunded", paymentRequestService.markRefunded(
                request.pathId("payment request"), note, request.currentUser().id()));
    }

    /** Called by Kasera, which signs the exact bytes of the body. */
    private Response receiveWebhook(Request request) {
        paymentRequestService.receiveWebhook(request.rawBody(), request.header("Kasera-Signature-V1"));
        return Response.ok("received", null);
    }
}
