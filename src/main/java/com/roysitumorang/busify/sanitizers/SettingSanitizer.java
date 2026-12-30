package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.models.Setting;
import com.roysitumorang.busify.router.RequestBody;

/** Reads the body of PUT /v1/setting. */
public final class SettingSanitizer {
    private SettingSanitizer() {
    }

    public static Setting setting(RequestBody body) {
        Setting setting = new Setting(
                body.text("company_name", 100),
                body.optionalText("address", 500),
                body.optionalText("phone", 30),
                body.integer("seat_hold_minutes", 1, 1_440),
                body.integer("free_cancellation_hours", 0, 720),
                body.integer("no_refund_hours", 0, 720),
                body.integer("cancellation_fee_percent", 0, 100),
                body.integer("bus_turnaround_minutes", 0, 1_440),
                body.integer("reminder_days", 1, 365),
                body.integer("reminder_km", 0, 100_000),
                body.integer("annual_leave_days", 0, 365));
        body.require(
                setting.noRefundHours() <= setting.freeCancellationHours(),
                "no_refund_hours",
                "must be at most free_cancellation_hours");
        body.finish();
        return setting;
    }
}
