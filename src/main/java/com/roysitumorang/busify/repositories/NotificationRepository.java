package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.CurrentUser;
import com.roysitumorang.busify.models.Notification;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Role;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Table notifications. */
public final class NotificationRepository {
    private static final String COLUMNS = """
            notifications.id, notifications.role, notifications.user_id, notifications.kind, notifications.title
            , notifications.body, notifications.record_id, notifications.created_at, notifications.read_by
            , notifications.read_at""";
    private static final PageQuery PAGE = new PageQuery("notifications", COLUMNS, "", "notifications.id DESC");

    /** The reader's own notifications and those for their role; an owner sees those for every role. */
    public Page<Notification> findNotifications(
            SqlSession session, CurrentUser reader, boolean onlyUnread, PageRequest page) {
        SqlConditions conditions = new SqlConditions();
        if (reader.role() == Role.OWNER) {
            conditions.add("(notifications.user_id = ? OR notifications.role IS NOT NULL)", reader.id());
        } else {
            conditions.add("(notifications.user_id = ? OR notifications.role = ?)", reader.id(), reader.role());
        }
        if (onlyUnread) {
            conditions.add("notifications.read_at IS NULL");
        }
        return PAGE.find(session, conditions, page, NotificationRepository::map);
    }

    public Optional<Notification> find(SqlSession session, UUID id) {
        return session.findOne(
                NotificationRepository::map, "SELECT " + COLUMNS + " FROM notifications WHERE id = $1", id);
    }

    /** Returns the new notification's id, or empty when the same one was written before. */
    public Optional<UUID> insertOnce(SqlSession session, Notification.Input input, Instant now) {
        return session.findOne(
                row -> row.uuid("id"),
                """
                INSERT INTO notifications (role, user_id, kind, title, body, record_id, occasion, created_at)
                VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
                ON CONFLICT ON CONSTRAINT notifications_occasion_key DO NOTHING
                RETURNING id""",
                input.role(), input.userId(), input.kind(), input.title(), input.body(), input.recordId(),
                input.occasion(), now);
    }

    /** Returns false when there is no such notification for the reader. */
    public boolean markRead(SqlSession session, UUID id, CurrentUser reader, Instant now) {
        return session.execute(
                """
                UPDATE notifications SET read_by = coalesce(read_by, $1), read_at = coalesce(read_at, $2)
                WHERE id = $3 AND (user_id = $1 OR role = $4 OR ($4 = 'owner' AND role IS NOT NULL))""",
                reader.id(), now, id, reader.role()) == 1;
    }

    private static Notification map(ResultRow row) {
        return new Notification(
                row.uuid("id"),
                row.choice("role", Role.class),
                row.uuid("user_id"),
                row.choice("kind", Notification.Kind.class),
                row.text("title"),
                row.text("body"),
                row.uuid("record_id"),
                row.time("created_at"),
                row.uuid("read_by"),
                row.time("read_at"));
    }
}
