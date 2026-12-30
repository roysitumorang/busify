package com.roysitumorang.busify.cron;

import com.roysitumorang.busify.helper.CompanyClock;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SchedulerTest {
    @Test
    @DisplayName("a daily task waits until its time, today or tomorrow")
    void untilNext() {
        CompanyClock clock = new CompanyClock(
                Clock.fixed(Instant.parse("2027-06-01T23:00:00Z"), ZoneOffset.UTC), ZoneId.of("Asia/Jakarta"));
        assertEquals(Duration.ofHours(1), Scheduler.untilNext(LocalTime.of(7, 0), clock));
        assertEquals(Duration.ofHours(24), Scheduler.untilNext(LocalTime.of(6, 0), clock));
        assertEquals(Duration.ofHours(23), Scheduler.untilNext(LocalTime.of(5, 0), clock));
    }
}
