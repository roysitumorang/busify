package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.CurrentUser;
import com.roysitumorang.busify.models.Notification;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Role;
import java.time.Instant;
import java.util.UUID;

/** Table notifications. */
public final class NotificationRepository {
    private static final PageQuery PAGE = new PageQuery(
            "notifications",
            """
            notifications.id, notifications.role, notifications.kind, notifications.title, notifications.body
            , notifications.record_id, notifications.created_at, notifications.read_by, notifications.read_at""",
            "",
            "notifications.id DESC");

    public Page<Notification> findNotifications(SqlSession session, Role role, boolean onlyUnread, PageRequest page) {
        SqlConditions conditions = new SqlConditions();
        if (role != Role.OWNER) {
            conditions.add("notifications.role = ?", role);
        }
        if (onlyUnread) {
            conditions.add("notifications.read_at IS NULL");
        }
        return PAGE.find(session, conditions, page, NotificationRepository::map);
    }

    /** Returns false when the same warning was written before. */
    public boolean insertOnce(SqlSession session, Notification.Input input, Instant now) {
        return session.execute(
                """
                INSERT INTO notifications (role, kind, title, body, record_id, occasion, created_at)
                VALUES ($1, $2, $3, $4, $5, $6, $7)
                ON CONFLICT ON CONSTRAINT notifications_occasion_key DO NOTHING""",
                input.role(), input.kind(), input.title(), input.body(), input.recordId(), input.occasion(), now) == 1;
    }

    /** Returns false when there is no such notification for the role. */
    public boolean markRead(SqlSession session, UUID id, CurrentUser reader, Instant now) {
        return session.execute(
                """
                UPDATE notifications SET read_by = coalesce(read_by, $1), read_at = coalesce(read_at, $2)
                WHERE id = $3 AND (role = $4 OR $4 = 'owner')""",
                reader.id(), now, id, reader.role()) == 1;
    }

    private static Notification map(ResultRow row) {
        return new Notification(
                row.uuid("id"),
                row.choice("role", Role.class),
                row.choice("kind", Notification.Kind.class),
                row.text("title"),
                row.text("body"),
                row.uuid("record_id"),
                row.time("created_at"),
                row.uuid("read_by"),
                row.time("read_at"));
    }
}
