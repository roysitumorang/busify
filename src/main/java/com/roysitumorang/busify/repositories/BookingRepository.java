package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.Booking;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Payment;
import com.roysitumorang.busify.models.Ticket;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Tables bookings, tickets and payments. */
public final class BookingRepository {
    private static final String COLUMNS = """
            bookings.id, bookings.code, bookings.trip_id, bookings.from_stop, bookings.to_stop
            , bookings.contact_name, bookings.contact_phone, bookings.contact_email, bookings.status
            , bookings.total_amount, bookings.refund_amount, bookings.hold_expires_at, bookings.paid_at, bookings.cancelled_at
            , bookings.cancellation_reason, bookings.created_at, bookings.updated_at""";
    private static final PageQuery PAGE = new PageQuery("bookings", COLUMNS, "", "bookings.id DESC");
    private static final String TICKET_COLUMNS = """
            id, booking_id, trip_id, seat_number, lower(segment) AS from_stop, upper(segment) AS to_stop
            , passenger_name, passenger_id_number, price, status, boarded_at""";

    public Page<Booking> findBookings(SqlSession session, Booking.Filter filter, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .addIfPresent("bookings.trip_id = ?", filter.tripId())
                .addIfPresent("bookings.status = ?", filter.status())
                .addIfPresent("bookings.code = ?", filter.code())
                .addIndexedKeyword("bookings.contact_name", filter.contactName());
        return PAGE.find(session, conditions, page, BookingRepository::map);
    }

    public Optional<Booking> findBooking(SqlSession session, UUID id) {
        return session.findOne(BookingRepository::map, "SELECT " + COLUMNS + " FROM bookings WHERE id = $1", id);
    }

    public Optional<Booking> lockBooking(SqlSession session, UUID id) {
        return session.findOne(
                BookingRepository::map, "SELECT " + COLUMNS + " FROM bookings WHERE id = $1 FOR UPDATE", id);
    }

    public boolean isCodeTaken(SqlSession session, String code) {
        return session.findOne(row -> true, "SELECT id FROM bookings WHERE code = $1", code).isPresent();
    }

    /** The held and paid bookings of a trip, locked until the transaction ends. */
    public List<Booking> lockOpenBookings(SqlSession session, UUID tripId) {
        return session.findAll(
                BookingRepository::map,
                "SELECT " + COLUMNS
                        + " FROM bookings WHERE trip_id = $1 AND status IN ('held', 'paid') ORDER BY id FOR UPDATE",
                tripId);
    }

    /** Overdue holds, of one trip or of all; one that is being paid at this moment is skipped. */
    public List<UUID> lockExpiredHolds(SqlSession session, UUID tripId, Instant now) {
        return session.findAll(
                row -> row.uuid("id"),
                """
                SELECT id FROM bookings
                WHERE status = 'held' AND hold_expires_at <= $1 AND ($2::uuid IS NULL OR trip_id = $2)
                ORDER BY id
                LIMIT 500
                FOR UPDATE SKIP LOCKED""",
                now, tripId);
    }

    public UUID insert(
            SqlSession session,
            String code,
            Booking.Input input,
            long totalAmount,
            Instant holdExpiresAt,
            UUID createdBy,
            Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO bookings (
                    code, trip_id, from_stop, to_stop, contact_name, contact_phone, contact_email, status, total_amount
                    , hold_expires_at, created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, $3, $4, $5, $6, $7, 'held', $8, $9, $10, $11, $10, $11)
                RETURNING id""",
                code, input.tripId(), input.fromStop(), input.toStop(), input.contactName(), input.contactPhone(),
                input.contactEmail(), totalAmount, holdExpiresAt, createdBy, now);
    }

    /** A seat that is taken for a part of the same journey breaks tickets_seat_overlap. */
    public void insertTicket(
            SqlSession session, UUID bookingId, Booking.Input input, Booking.Passenger passenger, long price) {
        session.execute(
                """
                INSERT INTO tickets (
                    booking_id, trip_id, seat_number, segment, passenger_name, passenger_id_number, price, status
                ) VALUES ($1, $2, $3, int4range($4, $5), $6, $7, $8, 'held')""",
                bookingId, input.tripId(), passenger.seatNumber(), input.fromStop(), input.toStop(), passenger.name(),
                passenger.idNumber(), price);
    }

    public void updateContactEmail(SqlSession session, UUID id, String address, UUID updatedBy, Instant now) {
        session.execute(
                "UPDATE bookings SET contact_email = $1, updated_by = $2, updated_at = $3 WHERE id = $4",
                address, updatedBy, now, id);
    }

    public void markPaid(SqlSession session, UUID id, UUID updatedBy, Instant now) {
        session.execute(
                "UPDATE bookings SET status = 'paid', paid_at = $1, updated_by = $2, updated_at = $1 WHERE id = $3",
                now, updatedBy, id);
        session.execute("UPDATE tickets SET status = 'paid' WHERE booking_id = $1", id);
    }

    public void markCancelled(
            SqlSession session, UUID id, long refundAmount, String reason, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE bookings SET
                    status = 'cancelled', refund_amount = $1, cancellation_reason = $2, cancelled_at = $3
                    , updated_by = $4, updated_at = $3
                WHERE id = $5""",
                refundAmount, reason, now, updatedBy, id);
        session.execute("UPDATE tickets SET status = 'cancelled' WHERE booking_id = $1", id);
    }

    public void markExpired(SqlSession session, List<UUID> ids, Instant now) {
        session.execute("UPDATE bookings SET status = 'expired', updated_at = $1 WHERE id = ANY($2)", now, ids);
        session.execute("UPDATE tickets SET status = 'expired' WHERE booking_id = ANY($1)", ids);
    }

    public List<Ticket> findTickets(SqlSession session, UUID bookingId) {
        return session.findAll(
                BookingRepository::mapTicket,
                "SELECT " + TICKET_COLUMNS + " FROM tickets WHERE booking_id = $1 ORDER BY id",
                bookingId);
    }

    public Optional<Ticket> lockTicket(SqlSession session, UUID id) {
        return session.findOne(
                BookingRepository::mapTicket, "SELECT " + TICKET_COLUMNS + " FROM tickets WHERE id = $1 FOR UPDATE", id);
    }

    /** The passengers of a trip: paid or on board. */
    public List<Ticket> findManifest(SqlSession session, UUID tripId) {
        return session.findAll(
                BookingRepository::mapTicket,
                "SELECT " + TICKET_COLUMNS + """
                 FROM tickets
                WHERE trip_id = $1 AND status IN ('paid', 'boarded')
                ORDER BY lower(segment), length(seat_number), seat_number""",
                tripId);
    }

    /** The seats taken for at least a part of the journey. */
    public Set<String> findTakenSeats(SqlSession session, UUID tripId, int fromStop, int toStop) {
        return new HashSet<>(session.findAll(
                row -> row.text("seat_number"),
                """
                SELECT seat_number FROM tickets
                WHERE trip_id = $1 AND segment && int4range($2, $3) AND status = ANY($4)""",
                tripId, fromStop, toStop, Ticket.TAKING_THE_SEAT));
    }

    public void markBoarded(SqlSession session, UUID ticketId, Instant now) {
        session.execute("UPDATE tickets SET status = 'boarded', boarded_at = $1 WHERE id = $2", now, ticketId);
    }

    public void insertPayment(
            SqlSession session, UUID bookingId, Payment.Kind kind, Payment.Input input, UUID createdBy, Instant now) {
        session.execute(
                """
                INSERT INTO payments (booking_id, kind, method, amount, reference, created_by, created_at)
                VALUES ($1, $2, $3, $4, $5, $6, $7)""",
                bookingId, kind, input.method(), input.amount(), input.reference(), createdBy, now);
    }

    public List<Payment> findPayments(SqlSession session, UUID bookingId) {
        return session.findAll(
                row -> new Payment(
                        row.uuid("id"),
                        row.uuid("booking_id"),
                        row.choice("kind", Payment.Kind.class),
                        row.choice("method", Payment.Method.class),
                        row.number("amount"),
                        row.text("reference"),
                        row.time("created_at")),
                """
                SELECT id, booking_id, kind, method, amount, reference, created_at
                FROM payments WHERE booking_id = $1 ORDER BY id""",
                bookingId);
    }

    private static Booking map(ResultRow row) {
        return new Booking(
                row.uuid("id"),
                row.text("code"),
                row.uuid("trip_id"),
                row.integer("from_stop"),
                row.integer("to_stop"),
                row.text("contact_name"),
                row.text("contact_phone"),
                row.text("contact_email"),
                row.choice("status", Booking.Status.class),
                row.number("total_amount"),
                row.number("refund_amount"),
                row.time("hold_expires_at"),
                row.time("paid_at"),
                row.time("cancelled_at"),
                row.text("cancellation_reason"),
                row.time("created_at"),
                row.time("updated_at"));
    }

    private static Ticket mapTicket(ResultRow row) {
        return new Ticket(
                row.uuid("id"),
                row.uuid("booking_id"),
                row.uuid("trip_id"),
                row.text("seat_number"),
                row.integer("from_stop"),
                row.integer("to_stop"),
                row.text("passenger_name"),
                row.text("passenger_id_number"),
                row.number("price"),
                row.choice("status", Ticket.Status.class),
                row.time("boarded_at"));
    }
}
