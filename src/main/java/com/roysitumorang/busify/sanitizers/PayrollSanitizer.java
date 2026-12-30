package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.router.RequestBody;
import java.time.YearMonth;

/** Reads the body of POST /v1/payrolls. */
public final class PayrollSanitizer {
    private PayrollSanitizer() {
    }

    public static YearMonth month(RequestBody body) {
        int year = body.integer("year", 2000, 2200);
        int month = body.integer("month", 1, 12);
        body.finish();
        return YearMonth.of(year, month);
    }
}
