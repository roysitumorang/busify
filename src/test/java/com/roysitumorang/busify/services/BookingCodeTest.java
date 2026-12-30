package com.roysitumorang.busify.services;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class BookingCodeTest {
    @Test
    @DisplayName("BKG-09: codes are short, easy to read aloud, and differ")
    void codes() {
        Set<String> codes = new HashSet<>();
        for (int index = 0; index < 1_000; index++) {
            String code = BookingCode.next();
            assertTrue(code.matches("[2-9A-HJKMNP-TW-Z]{6}"), code);
            codes.add(code);
        }
        assertTrue(codes.size() > 990);
    }
}
