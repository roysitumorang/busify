package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.Email;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Table emails. */
public final class EmailRepository {
    private static final String COLUMNS =
            "id, booking_id, kind, recipient, subject, text_body, html_body, status, error, created_at, sent_at";

    public UUID insert(
            SqlSession session, UUID bookingId, Email.Kind kind, String recipient, Email.Content content, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO emails (booking_id, kind, recipient, subject, text_body, html_body, status, created_at)
                VALUES ($1, $2, $3, $4, $5, $6, 'queued', $7)
                RETURNING id""",
                bookingId, kind, recipient, content.subject(), content.textBody(), content.htmlBody(), now);
    }

    public Optional<Email> find(SqlSession session, UUID id) {
        return session.findOne(EmailRepository::map, "SELECT " + COLUMNS + " FROM emails WHERE id = $1", id);
    }

    public List<Email> findOfBooking(SqlSession session, UUID bookingId) {
        return session.findAll(
                EmailRepository::map,
                "SELECT " + COLUMNS + " FROM emails WHERE booking_id = $1 ORDER BY id DESC",
                bookingId);
    }

    public void markSent(SqlSession session, UUID id, Instant now) {
        session.execute("UPDATE emails SET status = 'sent', error = NULL, sent_at = $1 WHERE id = $2", now, id);
    }

    public void markFailed(SqlSession session, UUID id, String error) {
        session.execute("UPDATE emails SET status = 'failed', error = $1 WHERE id = $2", error, id);
    }

    private static Email map(ResultRow row) {
        return new Email(
                row.uuid("id"),
                row.uuid("booking_id"),
                row.choice("kind", Email.Kind.class),
                row.text("recipient"),
                row.text("subject"),
                row.text("text_body"),
                row.text("html_body"),
                row.choice("status", Email.Status.class),
                row.text("error"),
                row.time("created_at"),
                row.time("sent_at"));
    }
}
