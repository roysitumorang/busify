package com.roysitumorang.busify.models;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** One seat for one passenger. */
public record Ticket(
        UUID id,
        UUID bookingId,
        UUID tripId,
        String seatNumber,
        int fromStop,
        int toStop,
        String passengerName,
        String passengerIdNumber,
        long price,
        Status status,
        Instant boardedAt) {

    public enum Status implements TextValue { HELD, PAID, BOARDED, CANCELLED, EXPIRED }

    /** The statuses that take the seat; the constraint tickets_seat_overlap lists the same. */
    public static final List<Status> TAKING_THE_SEAT = List.of(Status.HELD, Status.PAID, Status.BOARDED);
}
