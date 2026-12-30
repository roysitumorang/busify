package com.roysitumorang.busify.helper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** The current time, and what day it is where the company works. Tests give it a fixed clock. */
public record CompanyClock(Clock clock, ZoneId timeZone) {
    public Instant now() {
        // PostgreSQL keeps nanoseconds, JSON clients often only microseconds
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    public LocalDate today() {
        return dateOf(now());
    }

    public LocalDate dateOf(Instant time) {
        return time.atZone(timeZone).toLocalDate();
    }

    public Instant startOf(LocalDate date) {
        return date.atStartOfDay(timeZone).toInstant();
    }

    public Instant at(LocalDate date, LocalTime time) {
        return date.atTime(time).atZone(timeZone).toInstant();
    }
}
