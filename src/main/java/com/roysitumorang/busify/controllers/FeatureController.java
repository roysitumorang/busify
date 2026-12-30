package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;

/** Which outside services are set up, so that an app hides what doesn't work. */
public final class FeatureController implements Controller {
    /** The features' names in JSON: online_payments, emails, push_notifications. */
    public record Features(boolean onlinePayments, boolean emails, boolean pushNotifications) {
    }

    private final Features features;

    public FeatureController(Features features) {
        this.features = features;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/features", Access.SIGNED_IN, request -> Response.ok(features));
    }
}
