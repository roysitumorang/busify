package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.models.PaymentRequest;
import com.roysitumorang.busify.router.RequestBody;

/** Reads the bodies of the online payment routes. */
public final class PaymentRequestSanitizer {
    private PaymentRequestSanitizer() {
    }

    public static PaymentRequest.Input paymentRequest(RequestBody body) {
        PaymentRequest.Input input = new PaymentRequest.Input(
                body.optionalText("payment_method", 32), body.flag("send_email", false));
        body.finish();
        return input;
    }

    public static String refundNote(RequestBody body) {
        String note = body.text("note", 500);
        body.finish();
        return note;
    }
}
