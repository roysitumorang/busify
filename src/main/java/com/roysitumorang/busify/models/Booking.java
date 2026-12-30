package com.roysitumorang.busify.models;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Seats sold together to one customer, for one trip and one journey. */
public record Booking(
        UUID id,
        String code,
        UUID tripId,
        int fromStop,
        int toStop,
        String contactName,
        String contactPhone,
        String contactEmail,
        Status status,
        long totalAmount,
        long refundAmount,
        Instant holdExpiresAt,
        Instant paidAt,
        Instant cancelledAt,
        String cancellationReason,
        Instant createdAt,
        Instant updatedAt) {

    /** held → paid or expired; held or paid → cancelled. */
    public enum Status implements TextValue { HELD, PAID, CANCELLED, EXPIRED }

    public record Passenger(String seatNumber, String name, String idNumber) {
    }

    public record Input(
            UUID tripId,
            int fromStop,
            int toStop,
            String contactName,
            String contactPhone,
            String contactEmail,
            List<Passenger> passengers) {
    }

    /** @param code a booking code, whatever its case */
    public record Filter(UUID tripId, Status status, String code, String contactName) {
    }

    public record Detail(
            Booking booking,
            List<Ticket> tickets,
            List<Payment> payments,
            List<PaymentRequest> paymentRequests,
            List<Email> emails) {
    }

    /** BKG-05: the hold ends after the setting's minutes, but never after the departure. */
    public static Instant holdExpiry(Instant now, int holdMinutes, Instant departureAt) {
        Instant expiry = now.plus(Duration.ofMinutes(holdMinutes));
        return expiry.isBefore(departureAt) ? expiry : departureAt;
    }

    /**
     * BKG-07: what the customer gets back when they cancel: everything until {@code freeCancellationHours} before
     * the departure, nothing in the last {@code noRefundHours}, and the price less the fee in between.
     */
    public static long refund(long paidAmount, Instant now, Instant departureAt, Setting setting) {
        Duration left = Duration.between(now, departureAt);
        if (left.compareTo(Duration.ofHours(setting.freeCancellationHours())) >= 0) {
            return paidAmount;
        }
        if (left.compareTo(Duration.ofHours(setting.noRefundHours())) < 0) {
            return 0;
        }
        return paidAmount - Money.percent(paidAmount, setting.cancellationFeePercent());
    }
}
