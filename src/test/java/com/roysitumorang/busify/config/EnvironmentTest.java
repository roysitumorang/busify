package com.roysitumorang.busify.config;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnvironmentTest {
    @Test
    @DisplayName(".env: comments, blank lines and quotes")
    void parse() {
        Map<String, String> values = Environment.parse("""
                # a comment
                PORT=8081

                NAME="PT Bus Kita"
                URL=postgresql://host/db?a=b
                not a setting
                """);
        assertEquals(Map.of("PORT", "8081", "NAME", "PT Bus Kita", "URL", "postgresql://host/db?a=b"), values);
    }

    @Test
    @DisplayName("a missing or wrong setting names its variable")
    void wrongSettings() {
        Environment environment = new Environment(Map.of("PORT", "eighty", "EMPTY", " "));
        assertThrows(IllegalStateException.class, () -> environment.required("EMPTY"));
        String message = assertThrows(
                IllegalStateException.class, () -> environment.number("PORT", 8080, 1, 65_535)).getMessage();
        assertTrue(message.contains("PORT"));
        assertEquals(8080, environment.number("MISSING", 8080, 1, 65_535));
    }
}
