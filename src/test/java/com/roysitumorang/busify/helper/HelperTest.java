package com.roysitumorang.busify.helper;

import com.roysitumorang.busify.models.WorkOrder;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HelperTest {
    @Test
    @DisplayName("times keep their nanoseconds, also before 1970")
    void nanoTime() {
        for (String text : List.of("2026-12-30T02:12:00.123456789Z", "1969-12-31T23:59:59.999999999Z")) {
            Instant time = Instant.parse(text);
            assertEquals(time, NanoTime.fromNanos(NanoTime.toNanos(time)));
        }
    }

    @Test
    @DisplayName("a password matches its own hash only, and two hashes of it differ")
    void passwords() {
        String hash = PasswordHasher.hash("rahasia123");
        assertTrue(PasswordHasher.matches("rahasia123", hash));
        assertFalse(PasswordHasher.matches("rahasia124", hash));
        assertFalse(PasswordHasher.matches("rahasia123", "not a hash"));
        assertNotEquals(hash, PasswordHasher.hash("rahasia123"));
    }

    @Test
    @DisplayName("today is the company's day, not the server's")
    void companyClock() {
        // 17:30 in UTC is already the next day in Jakarta
        Clock evening = Clock.fixed(Instant.parse("2026-12-30T17:30:00Z"), ZoneOffset.UTC);
        CompanyClock clock = new CompanyClock(evening, ZoneId.of("Asia/Jakarta"));
        assertEquals(LocalDate.of(2026, 12, 31), clock.today());
        assertEquals(Instant.parse("2026-12-30T17:00:00Z"), clock.startOf(clock.today()));
        assertEquals(Instant.parse("2026-12-31T00:30:00Z"), clock.at(clock.today(), LocalTime.of(7, 30)));
    }

    @Test
    @DisplayName("customers read money and dates in Indonesian")
    void indonesianText() {
        assertEquals("Rp1.250.000", IndonesianText.rupiah(1_250_000));
        assertEquals("Rp0", IndonesianText.rupiah(0));
        assertEquals("4 Juni 2027", IndonesianText.date(LocalDate.of(2027, 6, 4)));
        assertEquals("Jumat, 4 Juni 2027 pukul 08.05", IndonesianText.dateTime(
                Instant.parse("2027-06-04T01:05:00Z"), ZoneId.of("Asia/Jakarta")));
    }

    @Test
    @DisplayName("JSON has snake_case names, RFC 3339 times and enum values in lowercase")
    void json() {
        record Sample(UUID busId, Instant createdAt, LocalDate workDate, WorkOrder.Status status) {
        }
        Sample sample = new Sample(
                new UUID(0, 1), Instant.parse("2026-12-30T02:00:00Z"), LocalDate.of(2026, 12, 30),
                WorkOrder.Status.IN_PROGRESS);
        assertEquals(
                "{\"bus_id\":\"00000000-0000-0000-0000-000000000001\",\"created_at\":\"2026-12-30T02:00:00Z\""
                        + ",\"work_date\":\"2026-12-30\",\"status\":\"in_progress\"}",
                Json.toText(sample));
        assertEquals(sample, Json.fromText(Json.toText(sample), Sample.class));
    }
}
