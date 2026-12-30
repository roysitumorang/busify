package com.roysitumorang.busify.models;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** One departure of a bus on a route. */
public record Trip(
        UUID id,
        UUID routeId,
        String routeCode,
        String routeName,
        UUID busId,
        String registrationNumber,
        UUID busTypeId,
        String busTypeName,
        int capacity,
        Instant departureAt,
        Instant arrivalAt,
        LocalDate departureDate,
        Status status,
        Instant departedAt,
        Instant arrivedAt,
        String cancellationReason,
        Instant createdAt,
        Instant updatedAt) {

    /** TRP-05: scheduled → boarding → departed → arrived; scheduled or boarding → cancelled. */
    public enum Status implements TextValue {
        SCHEDULED, BOARDING, DEPARTED, ARRIVED, CANCELLED;

        public boolean canBecome(Status next) {
            return switch (this) {
                case SCHEDULED -> next == BOARDING || next == CANCELLED;
                case BOARDING -> next == DEPARTED || next == CANCELLED;
                case DEPARTED -> next == ARRIVED;
                case ARRIVED, CANCELLED -> false;
            };
        }
    }

    public enum Duty implements TextValue { DRIVER, CONDUCTOR }

    public record CrewInput(UUID employeeId, Duty duty) {
    }

    public record CrewMember(UUID employeeId, String employeeNumber, String fullName, Duty duty) {
    }

    public record Input(UUID routeId, UUID busId, Instant departureAt, List<CrewInput> crew) {
    }

    public record Assignment(UUID busId, List<CrewInput> crew) {
    }

    /** @param employeeId only trips with this employee in the crew */
    public record Filter(LocalDate date, UUID routeId, UUID busId, Status status, UUID employeeId) {
    }

    public record Detail(Trip trip, List<RouteStop> stops, List<CrewMember> crew) {
    }

    /** A journey for sale: what a customer sees after searching from city to city. */
    public record Offer(
            UUID tripId,
            String routeName,
            String busTypeName,
            List<String> facilities,
            int fromStop,
            String fromTerminal,
            int toStop,
            String toTerminal,
            Instant departureAt,
            Instant arrivalAt,
            long price,
            int availableSeats) {
    }

    public record Seat(String seatNumber, boolean isAvailable) {
    }

    /** When the bus leaves (or reaches) a stop, by the timetable. */
    public Instant timeAt(RouteStop stop) {
        return departureAt.plus(Duration.ofMinutes(stop.minutesFromStart()));
    }

    /** BKG-01: until the timetable's departure from the passenger's stop, and never after the bus left the first one. */
    public boolean isOnSale(RouteStop fromStop, Instant now) {
        boolean isRunning = switch (status) {
            case SCHEDULED, BOARDING -> true;
            case DEPARTED -> fromStop.stopOrder() > 1;
            case ARRIVED, CANCELLED -> false;
        };
        return isRunning && now.isBefore(timeAt(fromStop));
    }
}
