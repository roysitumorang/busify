package com.roysitumorang.busify.models;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;
import java.util.UUID;

/** An email to a customer about a booking. */
public record Email(
        UUID id,
        UUID bookingId,
        Kind kind,
        String recipient,
        String subject,
        @JsonIgnore String textBody,
        @JsonIgnore String htmlBody,
        Status status,
        String error,
        Instant createdAt,
        Instant sentAt) {

    public enum Kind implements TextValue { PAYMENT_LINK, TICKET, CANCELLATION }

    public enum Status implements TextValue { QUEUED, SENT, FAILED }

    public record Content(String subject, String textBody, String htmlBody) {
    }
}
