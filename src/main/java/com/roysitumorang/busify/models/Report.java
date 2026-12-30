package com.roysitumorang.busify.models;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;

/** The rows of the reports. */
public final class Report {
    private Report() {
    }

    /** One day of one route. {@code netAmount} is what was sold less what was given back that day. */
    public record Sales(
            LocalDate date,
            UUID routeId,
            String routeName,
            int ticketsSold,
            int ticketsRefunded,
            long salesAmount,
            long refundAmount,
            long netAmount) {
    }

    /** How full the arrived trips of a route were. */
    public record Occupancy(
            UUID routeId,
            String routeName,
            int tripCount,
            long ticketsSold,
            long passengersBoarded,
            long seatKmSold,
            long seatKmOffered,
            BigDecimal occupancyPercent,
            long salesAmount) {
    }

    /** What a bus cost and drove. {@code costPerKm} is null for a bus that didn't drive. */
    public record BusCost(
            UUID busId,
            String registrationNumber,
            int workOrderCount,
            long partsCost,
            long laborCost,
            long totalCost,
            long distanceKm,
            BigDecimal costPerKm) {
    }

    /** RPT-02: a percentage with one decimal; 0 when nothing was offered. */
    public static BigDecimal percent(long part, long whole) {
        return whole == 0
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(part).multiply(BigDecimal.valueOf(100))
                        .divide(BigDecimal.valueOf(whole), 1, RoundingMode.HALF_UP);
    }

    /** RPT-03 */
    public static BigDecimal costPerKm(long cost, long distanceKm) {
        return distanceKm == 0
                ? null
                : BigDecimal.valueOf(cost).divide(BigDecimal.valueOf(distanceKm), 0, RoundingMode.HALF_UP);
    }
}
