package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.RequestBody;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.services.PushService;

/** The browser of the signed-in user, for push notifications. */
public final class PushTargetController implements Controller {
    private final PushService pushService;

    public PushTargetController(PushService pushService) {
        this.pushService = pushService;
    }

    @Override
    public void mount(Router router) {
        router.post("/v1/push_targets", Access.SIGNED_IN, this::register)
                .delete("/v1/push_targets/{fid}", Access.SIGNED_IN, this::unregister);
    }

    private Response register(Request request) {
        RequestBody body = request.body();
        String installationId = body.text("fid", 100);
        body.require(
                installationId == null || installationId.matches("[A-Za-z0-9_-]{10,100}"),
                "fid",
                "must be a Firebase installation id");
        body.finish();
        pushService.register(request.currentUser(), installationId);
        return Response.noContent();
    }

    private Response unregister(Request request) {
        pushService.unregister(request.currentUser(), request.pathText("fid"));
        return Response.noContent();
    }
}
