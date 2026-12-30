package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.models.Setting;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.sanitizers.SettingSanitizer;
import com.roysitumorang.busify.services.SettingService;

/** The company's settings: read by everyone signed in, changed by an owner. */
public final class SettingController implements Controller {
    private final SettingService settingService;

    public SettingController(SettingService settingService) {
        this.settingService = settingService;
    }

    @Override
    public void mount(Router router) {
        router.get("/v1/setting", Access.SIGNED_IN, this::show)
                .put("/v1/setting", Access.OWNER, this::update);
    }

    private Response show(Request request) {
        return Response.ok(settingService.find());
    }

    private Response update(Request request) {
        Setting setting = SettingSanitizer.setting(request.body());
        return Response.ok("setting updated", settingService.update(setting, request.currentUser().id()));
    }
}
