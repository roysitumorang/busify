package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.externals.KaseraClient;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.PaymentRequest;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Table payment_requests. */
public final class PaymentRequestRepository {
    private static final String COLUMNS = """
            payment_requests.id, payment_requests.booking_id, bookings.code AS booking_code
            , payment_requests.payment_method, payment_requests.amount, payment_requests.status
            , payment_requests.gateway_reference, payment_requests.payment_type, payment_requests.payment_code
            , payment_requests.bank, payment_requests.checkout_url, payment_requests.expires_at
            , payment_requests.paid_at, payment_requests.note, payment_requests.created_at
            , payment_requests.updated_at""";
    private static final String JOINS = "JOIN bookings ON bookings.id = payment_requests.booking_id";
    private static final PageQuery PAGE =
            new PageQuery("payment_requests", COLUMNS, JOINS, "payment_requests.id DESC");

    public Page<PaymentRequest> findPaymentRequests(
            SqlSession session, PaymentRequest.Status status, PageRequest page) {
        SqlConditions conditions = new SqlConditions().addIfPresent("payment_requests.status = ?", status);
        return PAGE.find(session, conditions, page, PaymentRequestRepository::map);
    }

    public List<PaymentRequest> findOfBooking(SqlSession session, UUID bookingId) {
        return session.findAll(
                PaymentRequestRepository::map,
                "SELECT " + COLUMNS + " FROM payment_requests " + JOINS
                        + " WHERE payment_requests.booking_id = $1 ORDER BY payment_requests.id DESC",
                bookingId);
    }

    public Optional<PaymentRequest> find(SqlSession session, UUID id) {
        return findOne(session, id, "");
    }

    public Optional<PaymentRequest> lock(SqlSession session, UUID id) {
        return findOne(session, id, " FOR UPDATE OF payment_requests");
    }

    private static Optional<PaymentRequest> findOne(SqlSession session, UUID id, String lock) {
        return session.findOne(
                PaymentRequestRepository::map,
                "SELECT " + COLUMNS + " FROM payment_requests " + JOINS + " WHERE payment_requests.id = $1" + lock,
                id);
    }

    public UUID insert(
            SqlSession session,
            UUID bookingId,
            String paymentMethod,
            long amount,
            Instant expiresAt,
            UUID createdBy,
            Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO payment_requests (
                    booking_id, gateway, payment_method, amount, status, expires_at
                    , created_by, created_at, updated_by, updated_at
                ) VALUES ($1, 'kasera', $2, $3, 'pending', $4, $5, $6, $5, $6)
                RETURNING id""",
                bookingId, paymentMethod, amount, expiresAt, createdBy, now);
    }

    public void saveAnswer(SqlSession session, UUID id, KaseraClient.Transaction transaction, Instant now) {
        session.execute(
                """
                UPDATE payment_requests SET
                    gateway_reference = $1, payment_type = $2, payment_code = $3, bank = $4, checkout_url = $5
                    , updated_at = $6
                WHERE id = $7""",
                transaction.reference(), transaction.paymentType(), transaction.paymentCode(), transaction.bank(),
                transaction.checkoutUrl(), now, id);
    }

    public void updateStatus(
            SqlSession session,
            UUID id,
            PaymentRequest.Status status,
            String gatewayReference,
            Instant paidAt,
            String note,
            UUID updatedBy,
            Instant now) {
        session.execute(
                """
                UPDATE payment_requests SET
                    status = $1
                    , gateway_reference = coalesce(gateway_reference, $2)
                    , paid_at = coalesce($3, paid_at)
                    , note = coalesce($4, note)
                    , updated_by = $5
                    , updated_at = $6
                WHERE id = $7""",
                status, gatewayReference, paidAt, note, updatedBy, now, id);
    }

    private static PaymentRequest map(ResultRow row) {
        return new PaymentRequest(
                row.uuid("id"),
                row.uuid("booking_id"),
                row.text("booking_code"),
                row.text("payment_method"),
                row.number("amount"),
                row.choice("status", PaymentRequest.Status.class),
                row.text("gateway_reference"),
                row.choice("payment_type", PaymentRequest.Type.class),
                row.text("payment_code"),
                row.text("bank"),
                row.text("checkout_url"),
                row.time("expires_at"),
                row.time("paid_at"),
                row.text("note"),
                row.time("created_at"),
                row.time("updated_at"));
    }
}
