package com.roysitumorang.busify.helper;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Money and dates as customers and staff read them, in emails and notifications. */
public final class IndonesianText {
    private static final Locale INDONESIAN = Locale.of("id", "ID");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", INDONESIAN);
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy 'pukul' HH.mm", INDONESIAN);

    private IndonesianText() {
    }

    /** Rp1.250.000 */
    public static String rupiah(long amount) {
        return "Rp" + String.format(Locale.ROOT, "%,d", amount).replace(',', '.');
    }

    /** 4 Juni 2027 */
    public static String date(LocalDate date) {
        return DATE.format(date);
    }

    /** Jumat, 4 Juni 2027 pukul 08.00 */
    public static String dateTime(Instant time, ZoneId timeZone) {
        return DATE_TIME.format(time.atZone(timeZone));
    }
}
