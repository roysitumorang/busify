package com.roysitumorang.busify.models;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rules of routes, trips, bookings, events and reports that need no database. */
class TicketingRulesTest {
    private static final Instant DEPARTURE = Instant.parse("2027-06-02T01:00:00Z");
    private static final Setting SETTING = new Setting("Bus", null, null, 30, 24, 2, 25, 60, 30, 1_000, 12);

    private static RouteStop.Input stop(int distanceKm, int minutes) {
        return new RouteStop.Input(UUID.randomUUID(), distanceKm, minutes);
    }

    @Test
    @DisplayName("RTE-01: stops start at 0 and go on")
    void stops() {
        assertTrue(Route.areStopsInOrder(List.of(stop(0, 0), stop(100, 120), stop(300, 360))));
        assertFalse(Route.areStopsInOrder(List.of(stop(0, 0))));
        assertFalse(Route.areStopsInOrder(List.of(stop(1, 0), stop(100, 120))));
        assertFalse(Route.areStopsInOrder(List.of(stop(0, 0), stop(100, 120), stop(100, 130))));
        assertFalse(Route.areStopsInOrder(List.of(stop(0, 0), stop(100, 120), stop(200, 120))));
    }

    private static Trip trip(Trip.Status status) {
        return new Trip(null, null, null, null, null, null, null, null, 12, DEPARTURE,
                DEPARTURE.plus(Duration.ofHours(6)), null, status, null, null, null, null, null);
    }

    @Test
    @DisplayName("BKG-01: on sale until the timetable's departure from the passenger's stop")
    void sale() {
        RouteStop first = new RouteStop(1, null, null, null, 0, 0);
        RouteStop second = new RouteStop(2, null, null, null, 100, 120);
        Instant before = DEPARTURE.minusSeconds(1);
        assertTrue(trip(Trip.Status.SCHEDULED).isOnSale(first, before));
        assertFalse(trip(Trip.Status.SCHEDULED).isOnSale(first, DEPARTURE));
        // the bus left the first stop early
        assertFalse(trip(Trip.Status.DEPARTED).isOnSale(first, before));
        assertTrue(trip(Trip.Status.DEPARTED).isOnSale(second, DEPARTURE.plusSeconds(7_199)));
        assertFalse(trip(Trip.Status.DEPARTED).isOnSale(second, DEPARTURE.plusSeconds(7_200)));
        assertFalse(trip(Trip.Status.CANCELLED).isOnSale(second, before));
    }

    @Test
    @DisplayName("TRP-05: which status follows which")
    void tripStatus() {
        assertTrue(Trip.Status.SCHEDULED.canBecome(Trip.Status.BOARDING));
        assertFalse(Trip.Status.SCHEDULED.canBecome(Trip.Status.DEPARTED));
        assertTrue(Trip.Status.BOARDING.canBecome(Trip.Status.CANCELLED));
        assertFalse(Trip.Status.DEPARTED.canBecome(Trip.Status.CANCELLED));
        assertTrue(Trip.Status.DEPARTED.canBecome(Trip.Status.ARRIVED));
    }

    @Test
    @DisplayName("BKG-05: a hold never lasts past the departure")
    void holds() {
        assertEquals(DEPARTURE.minusSeconds(1_800), Booking.holdExpiry(DEPARTURE.minusSeconds(3_600), 30, DEPARTURE));
        assertEquals(DEPARTURE, Booking.holdExpiry(DEPARTURE.minusSeconds(60), 30, DEPARTURE));
    }

    @Test
    @DisplayName("BKG-07: everything, the price less the fee, or nothing")
    void refunds() {
        assertEquals(100_001, Booking.refund(100_001, DEPARTURE.minus(Duration.ofHours(24)), DEPARTURE, SETTING));
        // 25% of 100,001 is 25,000.25, rounded to 25,000
        assertEquals(75_001, Booking.refund(
                100_001, DEPARTURE.minus(Duration.ofHours(24)).plusSeconds(1), DEPARTURE, SETTING));
        assertEquals(75_001, Booking.refund(100_001, DEPARTURE.minus(Duration.ofHours(2)), DEPARTURE, SETTING));
        assertEquals(0, Booking.refund(
                100_001, DEPARTURE.minus(Duration.ofHours(2)).plusSeconds(1), DEPARTURE, SETTING));
    }

    @Test
    @DisplayName("EVT-04: a failed event waits 10 s, 40 s, 90 s, then 160 s")
    void retries() {
        assertEquals(List.of(10L, 40L, 90L, 160L),
                Stream.of(1, 2, 3, 4).map(attempt -> Event.retryDelay(attempt).toSeconds()).toList());
        Event failed = new Event(new UUID(0, 1), "trip.arrived", new UUID(0, 2), 0, null, DEPARTURE).failed("why");
        assertEquals(1, failed.attempts());
        assertEquals("why", failed.lastError());
        assertEquals(List.of("ticketing", "assets", "messages"), EventName.topics());
    }

    @Test
    @DisplayName("RPT-02, RPT-03: percentages and costs per km")
    void reports() {
        assertEquals(new BigDecimal("33.3"), Report.percent(1, 3));
        assertEquals(BigDecimal.ZERO, Report.percent(0, 0));
        assertEquals(new BigDecimal("834"), Report.costPerKm(250_100, 300));
        assertNull(Report.costPerKm(250_000, 0));
    }

    @Test
    @DisplayName("money rounds half up to whole rupiah")
    void money() {
        assertEquals(4_200_000, Money.proportion(6_200_000, 21, 31));
        assertEquals(3, Money.proportion(5, 1, 2));
        assertEquals(1, Money.percent(4, 13));
    }
}
