package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.services.NotificationService;

/** The warnings for the signed-in user's role. */
public final class NotificationController implements Controller {
    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/notifications", Access.SIGNED_IN, this::index)
                .post("/v1/notifications/{id}/read", Access.SIGNED_IN, this::markRead);
    }

    private Response index(Request request) {
        boolean onlyUnread = "true".equals(request.query("unread"));
        return Response.ok(notificationService.findNotifications(request.currentUser(), onlyUnread, request.page()));
    }

    private Response markRead(Request request) {
        notificationService.markRead(request.pathId("notification"), request.currentUser());
        return Response.noContent();
    }
}
