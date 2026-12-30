package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.models.Attendance;
import com.roysitumorang.busify.models.Leave;
import com.roysitumorang.busify.models.Shift;
import com.roysitumorang.busify.router.RequestBody;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Reads the bodies of the shift, attendance and leave routes. */
public final class AttendanceSanitizer {
    private static final int MAXIMUM_ROSTER_DAYS = 31;

    private AttendanceSanitizer() {
    }

    public static Shift.Input shift(RequestBody body) {
        Shift.Input input = new Shift.Input(
                body.text("name", 50),
                body.timeOfDay("starts_at"),
                body.timeOfDay("ends_at"),
                body.integer("late_tolerance_minutes", 0, 240));
        body.require(
                input.startsAt() == null || !input.startsAt().equals(input.endsAt()),
                "ends_at",
                "must differ from starts_at");
        body.finish();
        return input;
    }

    public static Attendance.RosterInput roster(RequestBody body) {
        UUID employeeId = body.uuid("employee_id");
        UUID shiftId = body.uuid("shift_id");
        List<LocalDate> workDates = new ArrayList<>();
        for (String text : body.texts("work_dates", 10)) {
            try {
                workDates.add(LocalDate.parse(text));
            } catch (DateTimeParseException exception) {
                body.require(false, "work_dates", "must be dates such as 2026-12-31");
            }
        }
        body.require(
                !workDates.isEmpty() && workDates.size() <= MAXIMUM_ROSTER_DAYS,
                "work_dates",
                "must be 1 to " + MAXIMUM_ROSTER_DAYS + " dates");
        body.finish();
        return new Attendance.RosterInput(employeeId, shiftId, workDates);
    }

    public static Attendance.Correction correction(RequestBody body) {
        Attendance.Correction correction = new Attendance.Correction(
                body.time("clock_in_at"), body.optionalTime("clock_out_at"));
        body.require(
                correction.clockInAt() == null || correction.clockOutAt() == null
                        || !correction.clockOutAt().isBefore(correction.clockInAt()),
                "clock_out_at",
                "must not be before clock_in_at");
        body.finish();
        return correction;
    }

    public static Leave.Input leave(RequestBody body) {
        Leave.Input input = new Leave.Input(
                body.choice("leave_type", Leave.Type.class),
                body.date("starts_on"),
                body.date("ends_on"),
                body.text("reason", 500));
        if (input.startsOn() != null && input.endsOn() != null) {
            body.require(!input.endsOn().isBefore(input.startsOn()), "ends_on", "must not be before starts_on");
            // LEV-01: each leave counts for one calendar year
            body.require(
                    input.startsOn().getYear() == input.endsOn().getYear(),
                    "ends_on",
                    "must be in the same year as starts_on; request the next year's days separately");
        }
        body.finish();
        return input;
    }
}
