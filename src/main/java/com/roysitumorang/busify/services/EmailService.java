package com.roysitumorang.busify.services;

import com.roysitumorang.busify.externals.ExternalServiceException;
import com.roysitumorang.busify.externals.KirimEmailClient;
import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.helper.IndonesianText;
import com.roysitumorang.busify.helper.Log;
import com.roysitumorang.busify.models.Booking;
import com.roysitumorang.busify.models.Email;
import com.roysitumorang.busify.models.Event;
import com.roysitumorang.busify.models.EventName;
import com.roysitumorang.busify.models.PaymentRequest;
import com.roysitumorang.busify.models.Route;
import com.roysitumorang.busify.models.RouteStop;
import com.roysitumorang.busify.models.Trip;
import com.roysitumorang.busify.repositories.BookingRepository;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.EmailRepository;
import com.roysitumorang.busify.repositories.RouteRepository;
import com.roysitumorang.busify.repositories.SettingRepository;
import com.roysitumorang.busify.repositories.SqlSession;
import com.roysitumorang.busify.repositories.TripRepository;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Emails to customers. Rules: docs/specs/15-emails.md. Queueing writes the email in the caller's transaction; the
 * event email.requested then sends it, so a slow or broken mail service never stops the counter.
 */
public final class EmailService {
    private final Database database;
    private final EmailRepository emailRepository;
    private final BookingRepository bookingRepository;
    private final TripRepository tripRepository;
    private final RouteRepository routeRepository;
    private final SettingRepository settingRepository;
    private final KirimEmailClient kirimEmailClient;
    private final EventService eventService;
    private final CompanyClock clock;

    public EmailService(
            Database database,
            EmailRepository emailRepository,
            BookingRepository bookingRepository,
            TripRepository tripRepository,
            RouteRepository routeRepository,
            SettingRepository settingRepository,
            KirimEmailClient kirimEmailClient,
            EventService eventService,
            CompanyClock clock) {
        this.database = database;
        this.emailRepository = emailRepository;
        this.bookingRepository = bookingRepository;
        this.tripRepository = tripRepository;
        this.routeRepository = routeRepository;
        this.settingRepository = settingRepository;
        this.kirimEmailClient = kirimEmailClient;
        this.eventService = eventService;
        this.clock = clock;
    }

    public boolean isOn() {
        return kirimEmailClient.isOn();
    }

    public List<Email> findOfBooking(UUID bookingId) {
        return emailRepository.findOfBooking(database, bookingId);
    }

    public void queuePaymentLink(SqlSession transaction, PaymentRequest request) {
        if (request.checkoutUrl() == null) {
            throw ApplicationException.ruleBroken("this payment has no page to send");
        }
        queue(transaction, request.bookingId(), Email.Kind.PAYMENT_LINK, journey -> EmailContent.paymentLink(
                journey, request.checkoutUrl(), IndonesianText.dateTime(request.expiresAt(), clock.timeZone())));
    }

    public void queueTicket(SqlSession transaction, UUID bookingId) {
        queue(transaction, bookingId, Email.Kind.TICKET, EmailContent::ticket);
    }

    public void queueCancellation(SqlSession transaction, UUID bookingId) {
        queue(transaction, bookingId, Email.Kind.CANCELLATION, EmailContent::cancellation);
    }

    /** EML-01: only for a customer who left an address, and only when emails are set up. */
    private void queue(
            SqlSession transaction,
            UUID bookingId,
            Email.Kind kind,
            Function<EmailContent.Journey, Email.Content> writer) {
        Booking booking = bookingRepository.findBooking(transaction, bookingId).orElseThrow();
        if (!kirimEmailClient.isOn() || booking.contactEmail() == null) {
            return;
        }
        Trip trip = tripRepository.findTrip(transaction, booking.tripId()).orElseThrow();
        Route route = routeRepository.findRoute(transaction, trip.routeId(), true).orElseThrow();
        RouteStop from = route.stop(booking.fromStop());
        RouteStop to = route.stop(booking.toStop());
        Email.Content content = writer.apply(new EmailContent.Journey(
                settingRepository.find(transaction).companyName(),
                booking,
                bookingRepository.findTickets(transaction, bookingId),
                from.terminalName() + ", " + from.cityName(),
                to.terminalName() + ", " + to.cityName(),
                IndonesianText.dateTime(trip.timeAt(from), clock.timeZone()),
                trip.registrationNumber()));
        UUID id = emailRepository.insert(
                transaction, bookingId, kind, booking.contactEmail(), content, clock.now());
        eventService.publish(transaction, EventName.EMAIL_REQUESTED, id);
    }

    /** EML-03: sends the ticket again, to a corrected address. */
    public void resendTicket(UUID bookingId, String address, UUID updatedBy) {
        if (!kirimEmailClient.isOn()) {
            throw ApplicationException.ruleBroken("emails aren't set up");
        }
        database.inTransaction(transaction -> {
            Booking booking = bookingRepository.lockBooking(transaction, bookingId)
                    .orElseThrow(() -> ApplicationException.notFound("booking"));
            if (booking.status() != Booking.Status.PAID) {
                throw ApplicationException.ruleBroken("the booking isn't paid, it is " + booking.status().value());
            }
            bookingRepository.updateContactEmail(transaction, bookingId, address, updatedBy, clock.now());
            queueTicket(transaction, bookingId);
            return null;
        });
    }

    /** EML-02: handles email.requested. An exception makes the event come back later. */
    public void send(Event event) {
        Email email = emailRepository.find(database, event.recordId())
                .orElseThrow(() -> ApplicationException.notFound("email"));
        if (email.status() != Email.Status.QUEUED) {
            return;
        }
        try {
            kirimEmailClient.send(
                    settingRepository.find(database).companyName(),
                    email.recipient(),
                    email.subject(),
                    email.textBody(),
                    email.htmlBody());
            emailRepository.markSent(database, email.id(), clock.now());
        } catch (ExternalServiceException exception) {
            boolean isLastAttempt = event.attempts() + 1 >= Event.MAXIMUM_ATTEMPTS;
            if (!exception.isWorthRetrying() || isLastAttempt) {
                Log.error("EmailService-send", "ErrSend " + email.id(), exception);
                emailRepository.markFailed(database, email.id(), exception.getMessage());
                return;
            }
            throw exception;
        }
    }
}
