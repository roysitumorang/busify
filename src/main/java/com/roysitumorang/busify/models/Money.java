package com.roysitumorang.busify.models;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Money is whole rupiah in a long. */
public final class Money {
    /** Far above any real amount, and low enough that sums never overflow. */
    public static final long MAXIMUM = 1_000_000_000_000L;

    private Money() {
    }

    /** {@code amount × numerator ÷ denominator}, rounded half up to whole rupiah. */
    public static long proportion(long amount, long numerator, long denominator) {
        return BigDecimal.valueOf(amount)
                .multiply(BigDecimal.valueOf(numerator))
                .divide(BigDecimal.valueOf(denominator), 0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    public static long percent(long amount, int percent) {
        return proportion(amount, percent, 100);
    }
}
