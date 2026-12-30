package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** A payment asked from the gateway for a booking. */
public record PaymentRequest(
        UUID id,
        UUID bookingId,
        String bookingCode,
        String paymentMethod,
        long amount,
        Status status,
        String gatewayReference,
        Type paymentType,
        String paymentCode,
        String bank,
        String checkoutUrl,
        Instant expiresAt,
        Instant paidAt,
        String note,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * pending → paid, failed or expired. Money that came in and can't be used goes pending (or failed, or expired) →
     * refund_needed → refunded.
     */
    public enum Status implements TextValue {
        PENDING, PAID, FAILED, EXPIRED, REFUND_NEEDED, REFUNDED;

        /** Whether the money of this request is already dealt with. */
        public boolean hasMoney() {
            return this == PAID || this == REFUND_NEEDED || this == REFUNDED;
        }
    }

    /** What the customer pays with: a QRIS code, a virtual account number, or a page to open. */
    public enum Type implements TextValue { QR, PAYMENT_CODE, REDIRECT }

    /** @param paymentMethod null: the customer chooses on the gateway's page */
    public record Input(String paymentMethod, boolean sendsEmail) {
    }

    /** Whether the customer can still pay it, and with this method. */
    public boolean isOpenFor(String method, Instant now) {
        return status == Status.PENDING
                && gatewayReference != null
                && Objects.equals(paymentMethod, method)
                && now.isBefore(expiresAt);
    }
}
