package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.models.Booking;
import com.roysitumorang.busify.models.BusType;
import com.roysitumorang.busify.models.CurrentUser;
import com.roysitumorang.busify.models.EventName;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Payment;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.Route;
import com.roysitumorang.busify.models.RouteStop;
import com.roysitumorang.busify.models.Ticket;
import com.roysitumorang.busify.models.Trip;
import com.roysitumorang.busify.repositories.BookingRepository;
import com.roysitumorang.busify.repositories.BusTypeRepository;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.PaymentRequestRepository;
import com.roysitumorang.busify.repositories.RouteRepository;
import com.roysitumorang.busify.repositories.SettingRepository;
import com.roysitumorang.busify.repositories.SqlSession;
import com.roysitumorang.busify.repositories.TripRepository;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Selling seats at the counter: hold, pay, cancel, board. Rules: docs/specs/10-bookings.md. */
public final class BookingService {
    private final Database database;
    private final BookingRepository bookingRepository;
    private final TripRepository tripRepository;
    private final RouteRepository routeRepository;
    private final BusTypeRepository busTypeRepository;
    private final SettingRepository settingRepository;
    private final PaymentRequestRepository paymentRequestRepository;
    private final EmailService emailService;
    private final EventService eventService;
    private final CompanyClock clock;

    public BookingService(
            Database database,
            BookingRepository bookingRepository,
            TripRepository tripRepository,
            RouteRepository routeRepository,
            BusTypeRepository busTypeRepository,
            SettingRepository settingRepository,
            PaymentRequestRepository paymentRequestRepository,
            EmailService emailService,
            EventService eventService,
            CompanyClock clock) {
        this.database = database;
        this.bookingRepository = bookingRepository;
        this.tripRepository = tripRepository;
        this.routeRepository = routeRepository;
        this.busTypeRepository = busTypeRepository;
        this.settingRepository = settingRepository;
        this.paymentRequestRepository = paymentRequestRepository;
        this.emailService = emailService;
        this.eventService = eventService;
        this.clock = clock;
    }

    public Page<Booking> findBookings(Booking.Filter filter, PageRequest page) {
        return bookingRepository.findBookings(database, filter, page);
    }

    public Booking.Detail findBooking(UUID id) {
        Booking booking = bookingRepository.findBooking(database, id)
                .orElseThrow(() -> ApplicationException.notFound("booking"));
        return new Booking.Detail(
                booking,
                bookingRepository.findTickets(database, id),
                bookingRepository.findPayments(database, id),
                paymentRequestRepository.findOfBooking(database, id),
                emailService.findOfBooking(id));
    }

    /** Every seat of the bus, and whether it is free for the whole journey. */
    public List<Trip.Seat> findSeats(UUID tripId, int fromStop, int toStop) {
        Trip trip = findTrip(database, tripId);
        requireJourney(findRoute(database, trip), fromStop, toStop);
        Set<String> taken = bookingRepository.findTakenSeats(database, tripId, fromStop, toStop);
        return findBusType(database, trip).seatPlan().seatNumbers().stream()
                .map(seat -> new Trip.Seat(seat, !taken.contains(seat)))
                .toList();
    }

    public List<Ticket> findManifest(UUID tripId) {
        findTrip(database, tripId);
        return bookingRepository.findManifest(database, tripId);
    }

    /** Holds the seats until the customer pays. */
    public Booking.Detail create(Booking.Input input, UUID createdBy) {
        UUID id = database.inTransaction(transaction -> {
            Instant now = clock.now();
            Trip trip = tripRepository.lockTripForSale(transaction, input.tripId())
                    .orElseThrow(() -> ApplicationException.notFound("trip"));
            Route route = findRoute(transaction, trip);
            requireJourney(route, input.fromStop(), input.toStop());
            RouteStop fromStop = route.stop(input.fromStop());
            // BKG-01
            if (!trip.isOnSale(fromStop, now)) {
                throw ApplicationException.ruleBroken("this journey isn't on sale any more");
            }
            requireSeats(transaction, trip, input.passengers());
            // BKG-04
            long price = routeRepository.findPrice(
                            transaction,
                            trip.routeId(),
                            trip.busTypeId(),
                            input.fromStop(),
                            input.toStop(),
                            trip.departureDate())
                    .orElseThrow(() -> ApplicationException.ruleBroken("this journey has no fare yet"));

            // BKG-05: holds that ran out give their seats back before we look for a free one
            expireHolds(transaction, trip.id());
            UUID bookingId = bookingRepository.insert(
                    transaction,
                    findFreeCode(transaction),
                    input,
                    Math.multiplyExact(price, (long) input.passengers().size()),
                    Booking.holdExpiry(
                            now, settingRepository.find(transaction).seatHoldMinutes(), trip.timeAt(fromStop)),
                    createdBy,
                    now);
            for (Booking.Passenger passenger : input.passengers()) {
                bookingRepository.insertTicket(transaction, bookingId, input, passenger, price);
            }
            return bookingId;
        });
        return findBooking(id);
    }

    private static void requireJourney(Route route, int fromStop, int toStop) {
        route.stop(fromStop);
        route.stop(toStop);
        if (fromStop >= toStop) {
            throw ApplicationException.ruleBroken("to_stop must be after from_stop");
        }
    }

    /** BKG-02 */
    private void requireSeats(SqlSession transaction, Trip trip, List<Booking.Passenger> passengers) {
        List<String> seats = findBusType(transaction, trip).seatPlan().seatNumbers();
        for (Booking.Passenger passenger : passengers) {
            if (!seats.contains(passenger.seatNumber())) {
                throw ApplicationException.ruleBroken("the bus has no seat " + passenger.seatNumber());
            }
        }
    }

    private String findFreeCode(SqlSession transaction) {
        String code = BookingCode.next();
        while (bookingRepository.isCodeTaken(transaction, code)) {
            code = BookingCode.next();
        }
        return code;
    }

    /** BKG-06 */
    public Booking.Detail pay(UUID id, Payment.Input payment, UUID receivedBy) {
        database.inTransaction(transaction -> {
            Instant now = clock.now();
            Booking booking = lock(transaction, id);
            if (booking.status() != Booking.Status.HELD) {
                throw ApplicationException.ruleBroken("the booking is already " + booking.status().value());
            }
            if (!now.isBefore(booking.holdExpiresAt())) {
                throw ApplicationException.ruleBroken("the booking has expired, please book again");
            }
            if (payment.amount() != booking.totalAmount()) {
                throw ApplicationException.ruleBroken("the amount must be exactly " + booking.totalAmount());
            }
            savePayment(transaction, booking, payment, receivedBy);
            return null;
        });
        return findBooking(id);
    }

    /**
     * PMT-03: books an online payment, in the gateway's transaction. The customer paid while the hold still ran, so a
     * hold that ended in the meantime comes back, as long as nobody else has the seats and the bus hasn't left.
     */
    public void payOnline(SqlSession transaction, UUID id, String reference) {
        Booking booking = lock(transaction, id);
        if (booking.status() == Booking.Status.EXPIRED) {
            Trip trip = findTrip(transaction, booking.tripId());
            if (!trip.isOnSale(findRoute(transaction, trip).stop(booking.fromStop()), clock.now())) {
                throw ApplicationException.ruleBroken("the booking has expired and the journey isn't on sale any more");
            }
        } else if (booking.status() != Booking.Status.HELD) {
            throw ApplicationException.ruleBroken("the booking is already " + booking.status().value());
        }
        // seats that were sold again break tickets_seat_overlap here
        savePayment(
                transaction, booking, new Payment.Input(Payment.Method.KASERA, booking.totalAmount(), reference), null);
    }

    private void savePayment(SqlSession transaction, Booking booking, Payment.Input payment, UUID receivedBy) {
        Instant now = clock.now();
        bookingRepository.insertPayment(transaction, booking.id(), Payment.Kind.PAYMENT, payment, receivedBy, now);
        bookingRepository.markPaid(transaction, booking.id(), receivedBy, now);
        eventService.publish(transaction, EventName.BOOKING_PAID, booking.id());
        emailService.queueTicket(transaction, booking.id());
    }

    /** BKG-07 */
    public Booking.Detail cancel(UUID id, String reason, Payment.Method refundMethod, UUID cancelledBy) {
        database.inTransaction(transaction -> {
            Booking booking = lock(transaction, id);
            if (booking.status() != Booking.Status.HELD && booking.status() != Booking.Status.PAID) {
                throw ApplicationException.ruleBroken("the booking is already " + booking.status().value());
            }
            Trip trip = findTrip(transaction, booking.tripId());
            Instant departureAt = trip.timeAt(findRoute(transaction, trip).stop(booking.fromStop()));
            if (!clock.now().isBefore(departureAt)) {
                throw ApplicationException.ruleBroken("the bus has already left");
            }
            boolean isOnBoard = bookingRepository.findTickets(transaction, id).stream()
                    .anyMatch(ticket -> ticket.status() == Ticket.Status.BOARDED);
            if (isOnBoard) {
                throw ApplicationException.ruleBroken("a passenger of this booking is already on board");
            }
            long refund = booking.status() == Booking.Status.HELD ? 0 : Booking.refund(
                    booking.totalAmount(), clock.now(), departureAt, settingRepository.find(transaction));
            cancel(transaction, booking, refund, refundMethod, reason, cancelledBy);
            return null;
        });
        return findBooking(id);
    }

    /**
     * TRP-09: when the company cancels, every paid booking gets everything back, the way it was paid; an online payment
     * by bank transfer.
     */
    public void cancelBookingsOfTrip(SqlSession transaction, UUID tripId, String reason, UUID cancelledBy) {
        for (Booking booking : bookingRepository.lockOpenBookings(transaction, tripId)) {
            boolean isPaid = booking.status() == Booking.Status.PAID;
            Payment.Method method = isPaid
                    ? bookingRepository.findPayments(transaction, booking.id()).getFirst().method()
                    : Payment.Method.CASH;
            // Kasera can't give back a QRIS or virtual account payment
            if (method == Payment.Method.KASERA) {
                method = Payment.Method.BANK_TRANSFER;
            }
            cancel(transaction, booking, isPaid ? booking.totalAmount() : 0, method, reason, cancelledBy);
        }
    }

    private void cancel(
            SqlSession transaction,
            Booking booking,
            long refund,
            Payment.Method refundMethod,
            String reason,
            UUID cancelledBy) {
        Instant now = clock.now();
        bookingRepository.markCancelled(transaction, booking.id(), refund, reason, cancelledBy, now);
        if (refund > 0) {
            Payment.Input payment = new Payment.Input(refundMethod, refund, null);
            bookingRepository.insertPayment(
                    transaction, booking.id(), Payment.Kind.REFUND, payment, cancelledBy, now);
        }
        // a booking that was never paid isn't in the sales
        if (booking.status() == Booking.Status.PAID) {
            eventService.publish(transaction, EventName.BOOKING_CANCELLED, booking.id());
            emailService.queueCancellation(transaction, booking.id());
        }
    }

    /** BKG-08 */
    public Ticket board(UUID ticketId, CurrentUser currentUser) {
        return database.inTransaction(transaction -> {
            Ticket ticket = bookingRepository.lockTicket(transaction, ticketId)
                    .orElseThrow(() -> ApplicationException.notFound("ticket"));
            if (currentUser.role() == Role.DRIVER
                    && !tripRepository.isInCrew(transaction, ticket.tripId(), currentUser.requireEmployeeId())) {
                throw ApplicationException.notFound("ticket");
            }
            Trip trip = findTrip(transaction, ticket.tripId());
            if (trip.status() != Trip.Status.BOARDING && trip.status() != Trip.Status.DEPARTED) {
                throw ApplicationException.ruleBroken("the trip isn't boarding, it is " + trip.status().value());
            }
            if (ticket.status() != Ticket.Status.PAID) {
                throw ApplicationException.ruleBroken("the ticket is " + ticket.status().value() + ", not paid");
            }
            bookingRepository.markBoarded(transaction, ticketId, clock.now());
            return bookingRepository.lockTicket(transaction, ticketId).orElseThrow();
        });
    }

    /** BKG-05: runs every minute, for all trips. */
    public void expireHolds() {
        database.inTransaction(transaction -> {
            expireHolds(transaction, null);
            return null;
        });
    }

    private void expireHolds(SqlSession transaction, UUID tripId) {
        List<UUID> expired = bookingRepository.lockExpiredHolds(transaction, tripId, clock.now());
        if (!expired.isEmpty()) {
            bookingRepository.markExpired(transaction, expired, clock.now());
        }
    }

    private Booking lock(SqlSession transaction, UUID id) {
        return bookingRepository.lockBooking(transaction, id)
                .orElseThrow(() -> ApplicationException.notFound("booking"));
    }

    private Trip findTrip(SqlSession session, UUID id) {
        return tripRepository.findTrip(session, id).orElseThrow(() -> ApplicationException.notFound("trip"));
    }

    private Route findRoute(SqlSession session, Trip trip) {
        return routeRepository.findRoute(session, trip.routeId(), true).orElseThrow();
    }

    private BusType findBusType(SqlSession session, Trip trip) {
        return busTypeRepository.findBusType(session, trip.busTypeId())
                .orElseThrow(() -> ApplicationException.notFound("bus type"));
    }
}
