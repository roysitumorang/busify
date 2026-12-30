package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.models.CurrentUser;
import com.roysitumorang.busify.models.Notification;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.NotificationRepository;
import com.roysitumorang.busify.repositories.SqlSession;
import java.util.UUID;

/** Warnings for the staff. Rules: docs/specs/13-notifications.md. */
public final class NotificationService {
    private final Database database;
    private final NotificationRepository notificationRepository;
    private final CompanyClock clock;

    public NotificationService(
            Database database, NotificationRepository notificationRepository, CompanyClock clock) {
        this.database = database;
        this.notificationRepository = notificationRepository;
        this.clock = clock;
    }

    public Page<Notification> findNotifications(CurrentUser currentUser, boolean onlyUnread, PageRequest page) {
        return notificationRepository.findNotifications(database, currentUser.role(), onlyUnread, page);
    }

    public void notifyOnce(SqlSession session, Notification.Input input) {
        notificationRepository.insertOnce(session, input, clock.now());
    }

    public void markRead(UUID id, CurrentUser currentUser) {
        if (!notificationRepository.markRead(database, id, currentUser, clock.now())) {
            throw ApplicationException.notFound("notification");
        }
    }
}
