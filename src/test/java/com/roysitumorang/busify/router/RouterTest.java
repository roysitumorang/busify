package com.roysitumorang.busify.router;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.models.Role;
import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouterTest {
    private static final Router.Handler HANDLER = request -> Response.noContent();

    @Test
    @DisplayName("finds the route by method and path, and reads the parameters of the path")
    void find() {
        Router router = new Router()
                .get("/v1/trips/search", Access.SIGNED_IN, HANDLER)
                .get("/v1/trips/{id}", Access.SIGNED_IN, HANDLER)
                .post("/v1/trips/{id}/cancel", Access.OWNER, HANDLER);
        assertEquals("/v1/trips/search", router.find("GET", "/v1/trips/search").orElseThrow().route().path());
        assertEquals("7", router.find("GET", "/v1/trips/7").orElseThrow().pathParameters().get("id"));
        assertEquals("7", router.find("POST", "/v1/trips/7/cancel").orElseThrow().pathParameters().get("id"));
        assertTrue(router.find("DELETE", "/v1/trips/7").isEmpty());
        assertTrue(router.find("GET", "/v1/trips/7/").isEmpty());
        assertTrue(router.find("GET", "/v1/trips").isEmpty());
    }

    @Test
    @DisplayName("USR-01: a route is open to its roles, and always to an owner")
    void access() {
        Access access = Access.only(Role.HR);
        assertTrue(access.allows(Role.HR));
        assertTrue(access.allows(Role.OWNER));
        assertFalse(access.allows(Role.DRIVER));
        assertTrue(Arrays.stream(Role.values()).allMatch(Access.SIGNED_IN::allows));
        assertEquals("owner, hr", access.describe());
        assertEquals("owner", Access.OWNER.describe());
    }

    @Test
    @DisplayName("reads the query string")
    void parseQuery() {
        assertEquals(Map.of("q", "bus kita", "page", "2", "low", ""), ApiServer.parseQuery("q=bus%20kita&page=2&low"));
        assertEquals(Map.of(), ApiServer.parseQuery(null));
        assertThrows(ApplicationException.class, () -> ApiServer.parseQuery("q=%zz"));
    }
}
