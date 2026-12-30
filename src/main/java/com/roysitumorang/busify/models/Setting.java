package com.roysitumorang.busify.models;

/**
 * The company and its rules, one row edited by an owner.
 *
 * @param seatHoldMinutes        how long an unpaid booking keeps its seats
 * @param freeCancellationHours  cancelled at least this long before departure: everything is refunded
 * @param noRefundHours          cancelled later than this before departure: nothing is refunded
 * @param cancellationFeePercent the fee between the two
 * @param busTurnaroundMinutes   the time a bus needs after a trip before its next one
 * @param reminderDays           warn this many days before a document, a licence or a service is due
 * @param reminderKm             warn this many km before a service is due
 * @param annualLeaveDays        annual leave per employee per calendar year
 */
public record Setting(
        String companyName,
        String address,
        String phone,
        int seatHoldMinutes,
        int freeCancellationHours,
        int noRefundHours,
        int cancellationFeePercent,
        int busTurnaroundMinutes,
        int reminderDays,
        int reminderKm,
        int annualLeaveDays) {
}
