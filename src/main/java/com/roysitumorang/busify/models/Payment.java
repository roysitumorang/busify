package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.UUID;

/** Money in (payment) or out (refund) of a booking, written down by the counter. */
public record Payment(
        UUID id, UUID bookingId, Kind kind, Method method, long amount, String reference, Instant createdAt) {

    public enum Kind implements TextValue { PAYMENT, REFUND }

    public enum Method implements TextValue { CASH, BANK_TRANSFER }

    public record Input(Method method, long amount, String reference) {
    }
}
