package com.roysitumorang.busify.services;

import com.roysitumorang.busify.externals.ExternalServiceException;
import com.roysitumorang.busify.externals.FirebaseClient;
import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.helper.Log;
import com.roysitumorang.busify.models.CurrentUser;
import com.roysitumorang.busify.models.Event;
import com.roysitumorang.busify.models.Notification;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.NotificationRepository;
import com.roysitumorang.busify.repositories.PushTargetRepository;
import java.util.List;
import java.util.Map;

/** Shows notifications on the staff's phones and computers. Rules: docs/specs/16-push-notifications.md. */
public final class PushService {
    private final Database database;
    private final PushTargetRepository pushTargetRepository;
    private final NotificationRepository notificationRepository;
    private final FirebaseClient firebaseClient;
    private final CompanyClock clock;

    public PushService(
            Database database,
            PushTargetRepository pushTargetRepository,
            NotificationRepository notificationRepository,
            FirebaseClient firebaseClient,
            CompanyClock clock) {
        this.database = database;
        this.pushTargetRepository = pushTargetRepository;
        this.notificationRepository = notificationRepository;
        this.firebaseClient = firebaseClient;
        this.clock = clock;
    }

    public void register(CurrentUser currentUser, String installationId) {
        pushTargetRepository.save(database, currentUser, installationId, clock.now());
    }

    public void unregister(CurrentUser currentUser, String installationId) {
        pushTargetRepository.deleteOwn(database, currentUser.id(), installationId);
    }

    /** Handles notification.created. */
    public void push(Event event) {
        if (!firebaseClient.isOn()) {
            return;
        }
        Notification notification = notificationRepository.find(database, event.recordId())
                .orElseThrow(() -> ApplicationException.notFound("notification"));
        Map<String, String> data = Map.of(
                "notification_id", notification.id().toString(),
                "kind", notification.kind().value(),
                "record_id", notification.recordId().toString());
        List<String> installationIds = pushTargetRepository.findInstallationIds(
                database, notification.role(), notification.userId(), clock.now());
        int reached = 0;
        ExternalServiceException lastError = null;
        for (String installationId : installationIds) {
            try {
                if (firebaseClient.send(installationId, notification.title(), notification.body(), data)) {
                    reached++;
                } else {
                    // PSH-03: the browser is gone, or its user turned notifications off
                    pushTargetRepository.delete(database, installationId);
                }
            } catch (ExternalServiceException exception) {
                Log.error("PushService-push", "ErrSend " + notification.id(), exception);
                lastError = exception;
            }
        }
        // PSH-04: trying again would show it twice on the browsers that got it, so only when nobody did
        if (reached == 0 && lastError != null && lastError.isWorthRetrying()) {
            throw lastError;
        }
    }
}
