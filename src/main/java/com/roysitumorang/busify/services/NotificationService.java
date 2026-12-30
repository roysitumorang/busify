package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.models.CurrentUser;
import com.roysitumorang.busify.models.EventName;
import com.roysitumorang.busify.models.Notification;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.NotificationRepository;
import com.roysitumorang.busify.repositories.SqlSession;
import com.roysitumorang.busify.repositories.UserRepository;
import java.util.UUID;

/** Messages for the staff. Rules: docs/specs/13-notifications.md. */
public final class NotificationService {
    private final Database database;
    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final EventService eventService;
    private final CompanyClock clock;

    public NotificationService(
            Database database,
            NotificationRepository notificationRepository,
            UserRepository userRepository,
            EventService eventService,
            CompanyClock clock) {
        this.database = database;
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.eventService = eventService;
        this.clock = clock;
    }

    public Page<Notification> findNotifications(CurrentUser currentUser, boolean onlyUnread, PageRequest page) {
        return notificationRepository.findNotifications(database, currentUser, onlyUnread, page);
    }

    /** Writes the notification, and the event that pushes it to the staff's browsers. */
    public void notifyOnce(SqlSession transaction, Notification.Input input) {
        notificationRepository.insertOnce(transaction, input, clock.now())
                .ifPresent(id -> eventService.publish(transaction, EventName.NOTIFICATION_CREATED, id));
    }

    /** For a caller without a transaction, such as a daily task. */
    public void notifyOnce(Notification.Input input) {
        database.inTransaction(transaction -> {
            notifyOnce(transaction, input);
            return null;
        });
    }

    /** NTF-03: for an employee with an account; without one there is nobody to tell. */
    public void notifyEmployee(
            SqlSession transaction,
            UUID employeeId,
            Notification.Kind kind,
            String title,
            String body,
            UUID recordId,
            String occasion) {
        userRepository.findIdByEmployee(transaction, employeeId).ifPresent(userId -> notifyOnce(
                transaction, Notification.Input.forUser(userId, kind, title, body, recordId, occasion)));
    }

    public void markRead(UUID id, CurrentUser currentUser) {
        if (!notificationRepository.markRead(database, id, currentUser, clock.now())) {
            throw ApplicationException.notFound("notification");
        }
    }
}
