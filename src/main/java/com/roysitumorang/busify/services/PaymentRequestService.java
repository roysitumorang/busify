package com.roysitumorang.busify.services;

import com.roysitumorang.busify.externals.ExternalServiceException;
import com.roysitumorang.busify.externals.KaseraClient;
import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.helper.IndonesianText;
import com.roysitumorang.busify.helper.Log;
import com.roysitumorang.busify.models.Booking;
import com.roysitumorang.busify.models.Notification;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.PaymentRequest;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.repositories.BookingRepository;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.PaymentRequestRepository;
import com.roysitumorang.busify.repositories.SqlSession;
import com.roysitumorang.busify.repositories.TripRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Online payments through Kasera Pay. Rules: docs/specs/14-online-payments.md.
 *
 * <p>Kasera is never called inside a transaction: a slow answer would hold a database connection.
 */
public final class PaymentRequestService {
    private final Database database;
    private final PaymentRequestRepository paymentRequestRepository;
    private final BookingRepository bookingRepository;
    private final BookingService bookingService;
    private final TripRepository tripRepository;
    private final KaseraClient kaseraClient;
    private final EmailService emailService;
    private final NotificationService notificationService;
    private final CompanyClock clock;

    public PaymentRequestService(
            Database database,
            PaymentRequestRepository paymentRequestRepository,
            BookingRepository bookingRepository,
            BookingService bookingService,
            TripRepository tripRepository,
            KaseraClient kaseraClient,
            EmailService emailService,
            NotificationService notificationService,
            CompanyClock clock) {
        this.database = database;
        this.paymentRequestRepository = paymentRequestRepository;
        this.bookingRepository = bookingRepository;
        this.bookingService = bookingService;
        this.tripRepository = tripRepository;
        this.kaseraClient = kaseraClient;
        this.emailService = emailService;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    /** The gateway's payment methods; none when online payments are off. */
    public List<KaseraClient.PaymentMethod> findPaymentMethods() {
        return kaseraClient.isOn() ? askGateway(kaseraClient::findPaymentMethods) : List.of();
    }

    public Page<PaymentRequest> findPaymentRequests(PaymentRequest.Status status, PageRequest page) {
        return paymentRequestRepository.findPaymentRequests(database, status, page);
    }

    public PaymentRequest find(UUID id) {
        return paymentRequestRepository.find(database, id)
                .orElseThrow(() -> ApplicationException.notFound("payment request"));
    }

    private record Prepared(UUID id, Booking booking, int minutes, LocalDate departureDate, boolean isNew) {
    }

    /** PMT-01 and PMT-02: asks the gateway for a payment that ends with the hold of the seats. */
    public PaymentRequest create(UUID bookingId, PaymentRequest.Input input, UUID createdBy) {
        if (!kaseraClient.isOn()) {
            throw ApplicationException.ruleBroken("online payments aren't set up");
        }
        Prepared prepared = database.inTransaction(transaction -> prepare(transaction, bookingId, input, createdBy));
        if (prepared.isNew()) {
            Booking booking = prepared.booking();
            KaseraClient.Order order = new KaseraClient.Order(
                    prepared.id(),
                    booking.code(),
                    booking.totalAmount(),
                    "Tiket bus, kode booking " + booking.code(),
                    input.paymentMethod(),
                    prepared.minutes(),
                    booking.contactName(),
                    booking.contactPhone(),
                    booking.contactEmail(),
                    prepared.departureDate());
            try {
                KaseraClient.Transaction transaction = askGateway(() -> kaseraClient.create(order));
                paymentRequestRepository.saveAnswer(database, prepared.id(), transaction, clock.now());
            } catch (ApplicationException exception) {
                changeStatus(prepared.id(), PaymentRequest.Status.FAILED, null, exception.getMessage());
                throw exception;
            }
        }
        PaymentRequest request = find(prepared.id());
        if (input.sendsEmail()) {
            database.inTransaction(transaction -> {
                emailService.queuePaymentLink(transaction, request);
                return null;
            });
        }
        return request;
    }

    private Prepared prepare(SqlSession transaction, UUID bookingId, PaymentRequest.Input input, UUID createdBy) {
        Instant now = clock.now();
        Booking booking = bookingRepository.lockBooking(transaction, bookingId)
                .orElseThrow(() -> ApplicationException.notFound("booking"));
        if (booking.status() != Booking.Status.HELD) {
            throw ApplicationException.ruleBroken("the booking is already " + booking.status().value());
        }
        if (input.sendsEmail() && !emailService.isOn()) {
            throw ApplicationException.ruleBroken("emails aren't set up");
        }
        if (input.sendsEmail() && booking.contactEmail() == null) {
            throw ApplicationException.ruleBroken("the booking has no email address");
        }
        int minutes = Math.toIntExact(Duration.between(now, booking.holdExpiresAt()).toMinutes());
        if (minutes < KaseraClient.MINIMUM_MINUTES) {
            throw ApplicationException.ruleBroken("too little time is left to pay online, please book again");
        }
        LocalDate departureDate = tripRepository.findTrip(transaction, booking.tripId()).orElseThrow().departureDate();
        // PMT-02: asking twice for the same method shows the same payment again
        for (PaymentRequest existing : paymentRequestRepository.findOfBooking(transaction, bookingId)) {
            if (existing.isOpenFor(input.paymentMethod(), now)) {
                return new Prepared(existing.id(), booking, minutes, departureDate, false);
            }
        }
        UUID id = paymentRequestRepository.insert(
                transaction,
                bookingId,
                input.paymentMethod(),
                booking.totalAmount(),
                now.plus(Duration.ofMinutes(minutes)),
                createdBy,
                now);
        return new Prepared(id, booking, minutes, departureDate, true);
    }

    /** Handles a webhook of Kasera. Anything but an exception tells Kasera to stop sending it. */
    public void receiveWebhook(byte[] body, String signature) {
        // PMT-04
        KaseraClient.Webhook webhook = kaseraClient.readWebhook(body, signature, clock.now())
                .orElseThrow(() -> ApplicationException.notSignedIn("the signature is missing, wrong or too old"));
        if (!webhook.type().startsWith("payment.")) {
            return;
        }
        UUID id = readId(webhook.externalId());
        switch (webhook.type()) {
            case "payment.paid" -> confirm(id, webhook.reference(), webhook.amount(), webhook.paidAt());
            case "payment.failed" -> changeStatus(
                    id, PaymentRequest.Status.FAILED, webhook.reference(), webhook.note());
            case "payment.expired" -> changeStatus(id, PaymentRequest.Status.EXPIRED, webhook.reference(), null);
            default -> Log.info("PaymentRequestService-receiveWebhook", "ignored " + webhook.type());
        }
    }

    private static UUID readId(String externalId) {
        try {
            return UUID.fromString(String.valueOf(externalId));
        } catch (IllegalArgumentException exception) {
            throw ApplicationException.notFound("payment request");
        }
    }

    /** PMT-06: asks the gateway itself, for when a webhook got lost. */
    public PaymentRequest check(UUID id) {
        PaymentRequest request = find(id);
        if (request.gatewayReference() == null || request.status().hasMoney()) {
            return request;
        }
        KaseraClient.Transaction transaction = askGateway(() -> kaseraClient.find(request.gatewayReference()));
        switch (transaction.status()) {
            case "succeeded" -> confirm(id, transaction.reference(), request.amount(), clock.now());
            case "failed", "canceled" -> changeStatus(id, PaymentRequest.Status.FAILED, null, null);
            case "expired" -> changeStatus(id, PaymentRequest.Status.EXPIRED, null, null);
            default -> { }
        }
        return find(id);
    }

    /** PMT-03: the money is there. It pays the booking, or, when that can't be any more, has to go back (PMT-05). */
    private void confirm(UUID id, String reference, long amount, Instant paidAt) {
        PaymentRequest request = find(id);
        if (amount != request.amount()) {
            throw ApplicationException.ruleBroken("the amount must be " + request.amount());
        }
        try {
            database.inTransaction(transaction -> {
                if (lockOpen(transaction, id)) {
                    bookingService.payOnline(transaction, request.bookingId(), reference);
                    paymentRequestRepository.updateStatus(
                            transaction, id, PaymentRequest.Status.PAID, reference, paidAt, null, null, clock.now());
                    notificationService.notifyOnce(transaction, Notification.Input.forRole(
                            Role.TICKETING,
                            Notification.Kind.ONLINE_PAYMENT_RECEIVED,
                            "Booking " + request.bookingCode() + " lunas",
                            "Pembayaran online " + IndonesianText.rupiah(amount) + " untuk booking "
                                    + request.bookingCode() + " sudah masuk.",
                            request.bookingId(),
                            id.toString()));
                }
                return null;
            });
        } catch (ApplicationException exception) {
            // the first transaction is undone; the money is still there
            database.inTransaction(transaction -> {
                if (lockOpen(transaction, id)) {
                    paymentRequestRepository.updateStatus(
                            transaction, id, PaymentRequest.Status.REFUND_NEEDED, reference, paidAt,
                            exception.getMessage(), null, clock.now());
                    notificationService.notifyOnce(transaction, Notification.Input.forRole(
                            Role.TICKETING,
                            Notification.Kind.REFUND_NEEDED,
                            "Kembalikan uang booking " + request.bookingCode(),
                            "Pembayaran online " + IndonesianText.rupiah(amount) + " untuk booking "
                                    + request.bookingCode() + " masuk, tetapi booking itu tidak bisa dibayar lagi.",
                            request.bookingId(),
                            id.toString()));
                }
                return null;
            });
        }
    }

    /** Returns false when the money was dealt with before: Kasera may send a webhook more than once. */
    private boolean lockOpen(SqlSession transaction, UUID id) {
        return !paymentRequestRepository.lock(transaction, id).orElseThrow().status().hasMoney();
    }

    private void changeStatus(UUID id, PaymentRequest.Status status, String reference, String note) {
        find(id);
        database.inTransaction(transaction -> {
            if (lockOpen(transaction, id)) {
                paymentRequestRepository.updateStatus(
                        transaction, id, status, reference, null, note, null, clock.now());
            }
            return null;
        });
    }

    /** PMT-05: staff gave the money back, by bank transfer for instance. */
    public PaymentRequest markRefunded(UUID id, String note, UUID refundedBy) {
        database.inTransaction(transaction -> {
            PaymentRequest request = paymentRequestRepository.lock(transaction, id)
                    .orElseThrow(() -> ApplicationException.notFound("payment request"));
            if (request.status() != PaymentRequest.Status.REFUND_NEEDED) {
                throw ApplicationException.ruleBroken("the payment needs no refund, it is " + request.status().value());
            }
            paymentRequestRepository.updateStatus(
                    transaction, id, PaymentRequest.Status.REFUNDED, null, null, note, refundedBy, clock.now());
            return null;
        });
        return find(id);
    }

    /** Turns the gateway's trouble into an answer for the counter. */
    private static <T> T askGateway(Supplier<T> question) {
        try {
            return question.get();
        } catch (ExternalServiceException exception) {
            Log.error("PaymentRequestService-askGateway", "ErrGet", exception);
            throw exception.isWorthRetrying()
                    ? ApplicationException.serviceFailed("the payment gateway doesn't answer, please try again")
                    : ApplicationException.serviceFailed("the payment gateway refused: " + exception.getMessage());
        }
    }
}
