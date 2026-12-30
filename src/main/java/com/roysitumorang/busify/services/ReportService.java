package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.models.Booking;
import com.roysitumorang.busify.models.Event;
import com.roysitumorang.busify.models.Report;
import com.roysitumorang.busify.models.Route;
import com.roysitumorang.busify.models.Ticket;
import com.roysitumorang.busify.models.Trip;
import com.roysitumorang.busify.models.WorkOrder;
import com.roysitumorang.busify.repositories.BookingRepository;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.MaintenanceRepository;
import com.roysitumorang.busify.repositories.ReportRepository;
import com.roysitumorang.busify.repositories.RouteRepository;
import com.roysitumorang.busify.repositories.SqlSession;
import com.roysitumorang.busify.repositories.TripRepository;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * The reports. Events add each sale, trip and work order to small tables, so a report reads a few rows instead of
 * every ticket. Rules: docs/specs/12-reports.md.
 */
public final class ReportService {
    private static final int MAXIMUM_DAYS = 366;

    private final Database database;
    private final ReportRepository reportRepository;
    private final BookingRepository bookingRepository;
    private final TripRepository tripRepository;
    private final RouteRepository routeRepository;
    private final MaintenanceRepository maintenanceRepository;
    private final CompanyClock clock;

    public ReportService(
            Database database,
            ReportRepository reportRepository,
            BookingRepository bookingRepository,
            TripRepository tripRepository,
            RouteRepository routeRepository,
            MaintenanceRepository maintenanceRepository,
            CompanyClock clock) {
        this.database = database;
        this.reportRepository = reportRepository;
        this.bookingRepository = bookingRepository;
        this.tripRepository = tripRepository;
        this.routeRepository = routeRepository;
        this.maintenanceRepository = maintenanceRepository;
        this.clock = clock;
    }

    public List<Report.Sales> findSales(LocalDate from, LocalDate until) {
        requirePeriod(from, until);
        return reportRepository.findSales(database, from, until);
    }

    public List<Report.Occupancy> findOccupancy(LocalDate from, LocalDate until) {
        requirePeriod(from, until);
        return reportRepository.findOccupancy(database, from, until);
    }

    /** RPT-03: whole months, because costs are kept per month. */
    public List<Report.BusCost> findBusCosts(YearMonth from, YearMonth until) {
        requirePeriod(from.atDay(1), until.atEndOfMonth());
        return reportRepository.findBusCosts(database, from.atDay(1), until.atEndOfMonth());
    }

    private static void requirePeriod(LocalDate from, LocalDate until) {
        if (until.isBefore(from) || ChronoUnit.DAYS.between(from, until) >= MAXIMUM_DAYS) {
            throw ApplicationException.invalidRequest("until: must be 0 to " + (MAXIMUM_DAYS - 1) + " days after from");
        }
    }

    /** RPT-01: handles booking.paid. The sale counts on the day of the payment. */
    public void addSale(SqlSession transaction, Event event) {
        Booking booking = findBooking(transaction, event);
        reportRepository.addSale(
                transaction,
                clock.dateOf(booking.paidAt()),
                findTrip(transaction, booking.tripId()).routeId(),
                bookingRepository.findTickets(transaction, booking.id()).size(),
                booking.totalAmount());
    }

    /** RPT-01: handles booking.cancelled. The refund counts on the day of the cancellation. */
    public void addRefund(SqlSession transaction, Event event) {
        Booking booking = findBooking(transaction, event);
        reportRepository.addRefund(
                transaction,
                clock.dateOf(booking.cancelledAt()),
                findTrip(transaction, booking.tripId()).routeId(),
                bookingRepository.findTickets(transaction, booking.id()).size(),
                booking.refundAmount());
    }

    /** RPT-02: handles trip.arrived. Returns the trip and the distance it drove, for the odometer. */
    public TripDistance addTripResult(SqlSession transaction, Event event) {
        Trip trip = findTrip(transaction, event.recordId());
        Route route = routeRepository.findRoute(transaction, trip.routeId(), true).orElseThrow();
        List<Ticket> tickets = bookingRepository.findManifest(transaction, trip.id());
        long seatKmSold = tickets.stream()
                .mapToLong(ticket -> route.distanceBetween(ticket.fromStop(), ticket.toStop()))
                .sum();
        long boarded = tickets.stream().filter(ticket -> ticket.status() == Ticket.Status.BOARDED).count();
        int distanceKm = route.lastStop().distanceKm();
        reportRepository.insertTripResult(
                transaction,
                trip,
                distanceKm,
                tickets.size(),
                Math.toIntExact(boarded),
                seatKmSold,
                tickets.stream().mapToLong(Ticket::price).sum());
        return new TripDistance(trip.busId(), distanceKm);
    }

    public record TripDistance(UUID busId, int distanceKm) {
    }

    /** RPT-03: handles work_order.completed. */
    public void addBusCost(SqlSession transaction, Event event) {
        WorkOrder workOrder = maintenanceRepository.findWorkOrder(transaction, event.recordId())
                .orElseThrow(() -> ApplicationException.notFound("work order"));
        reportRepository.addBusCost(
                transaction,
                workOrder.busId(),
                clock.dateOf(workOrder.completedAt()).withDayOfMonth(1),
                workOrder.partsCost(),
                workOrder.laborCost());
    }

    private Booking findBooking(SqlSession transaction, Event event) {
        return bookingRepository.findBooking(transaction, event.recordId())
                .orElseThrow(() -> ApplicationException.notFound("booking"));
    }

    private Trip findTrip(SqlSession transaction, UUID id) {
        return tripRepository.findTrip(transaction, id).orElseThrow(() -> ApplicationException.notFound("trip"));
    }
}
