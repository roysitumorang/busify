package com.roysitumorang.busify.router;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.models.Role;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestBodyTest {
    private static RequestBody body(String json) {
        return RequestBody.parse(json.getBytes(StandardCharsets.UTF_8));
    }

    private static String problems(RequestBody body) {
        return assertThrows(ApplicationException.class, body::finish).getMessage();
    }

    @Test
    @DisplayName("reads each type of field")
    void rightFields() {
        RequestBody body = body("""
                {"name": "  Medan ", "count": 3, "is_open": true, "date": "2026-12-31", "time": "07:30",
                 "at": "2026-12-31T07:30:00+07:00", "role": "hr", "tags": ["a", "b"], "nothing": null}""");
        assertEquals("Medan", body.text("name", 10));
        assertEquals(3, body.integer("count", 1, 5));
        assertTrue(body.flag("is_open", false));
        assertEquals(LocalDate.of(2026, 12, 31), body.date("date"));
        assertEquals(LocalTime.of(7, 30), body.timeOfDay("time"));
        assertEquals(Instant.parse("2026-12-31T00:30:00Z"), body.time("at"));
        assertEquals(Role.HR, body.choice("role", Role.class));
        assertEquals(List.of("a", "b"), body.texts("tags", 5));
        assertNull(body.optionalText("nothing", 5));
        body.finish();
    }

    @Test
    @DisplayName("tells every problem at once, once per field")
    void everyProblem() {
        RequestBody body = body("{\"name\": 5, \"count\": 9, \"date\": \"31-12-2026\", \"price\": 1.5}");
        body.text("name", 10);
        body.integer("count", 1, 5);
        body.date("date");
        body.money("price");
        body.uuid("id");
        assertEquals(
                "name: must be text; count: must be a whole number from 1 to 5"
                        + "; date: must be a date such as 2026-12-31"
                        + "; price: must be a whole number from 0 to 1000000000000; id: is required",
                problems(body));
    }

    @Test
    @DisplayName("names the item of a list that has the problem")
    void children() {
        RequestBody body = body("{\"stops\": [{\"km\": 0}, {\"km\": -1}]}");
        for (RequestBody stop : body.children("stops", 1, 5)) {
            stop.integer("km", 0, 100);
        }
        assertEquals("stops[1].km: must be a whole number from 0 to 100", problems(body));
        RequestBody empty = body("{\"stops\": []}");
        empty.children("stops", 2, 5);
        assertEquals("stops: must be a list of 2 to 5 items", problems(empty));
    }

    @Test
    @DisplayName("a body that isn't an object is refused")
    void notAnObject() {
        for (String json : List.of("", "[1]", "{", "5", "null")) {
            assertThrows(ApplicationException.class, () -> body(json), json);
        }
    }
}
