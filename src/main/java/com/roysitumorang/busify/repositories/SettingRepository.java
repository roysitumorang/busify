package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.Setting;
import java.time.Instant;
import java.util.UUID;

/** Table settings: always one row. */
public final class SettingRepository {
    private static final String COLUMNS = """
            company_name, address, phone, seat_hold_minutes, free_cancellation_hours, no_refund_hours
            , cancellation_fee_percent, bus_turnaround_minutes, reminder_days, reminder_km, annual_leave_days""";

    public Setting find(SqlSession session) {
        return session.findExactlyOne(SettingRepository::map, "SELECT " + COLUMNS + " FROM settings");
    }

    public Setting update(SqlSession session, Setting setting, UUID updatedBy, Instant now) {
        return session.findExactlyOne(
                SettingRepository::map,
                """
                UPDATE settings SET
                    company_name = $1, address = $2, phone = $3, seat_hold_minutes = $4, free_cancellation_hours = $5
                    , no_refund_hours = $6, cancellation_fee_percent = $7, bus_turnaround_minutes = $8
                    , reminder_days = $9, reminder_km = $10, annual_leave_days = $11, updated_by = $12, updated_at = $13
                RETURNING """ + " " + COLUMNS,
                setting.companyName(), setting.address(), setting.phone(), setting.seatHoldMinutes(),
                setting.freeCancellationHours(), setting.noRefundHours(), setting.cancellationFeePercent(),
                setting.busTurnaroundMinutes(), setting.reminderDays(), setting.reminderKm(),
                setting.annualLeaveDays(), updatedBy, now);
    }

    private static Setting map(ResultRow row) {
        return new Setting(
                row.text("company_name"),
                row.text("address"),
                row.text("phone"),
                row.integer("seat_hold_minutes"),
                row.integer("free_cancellation_hours"),
                row.integer("no_refund_hours"),
                row.integer("cancellation_fee_percent"),
                row.integer("bus_turnaround_minutes"),
                row.integer("reminder_days"),
                row.integer("reminder_km"),
                row.integer("annual_leave_days"));
    }
}
