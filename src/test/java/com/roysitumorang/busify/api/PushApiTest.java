package com.roysitumorang.busify.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.roysitumorang.busify.helper.Json;
import com.roysitumorang.busify.models.Event;
import com.roysitumorang.busify.models.Role;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** docs/specs/16-push-notifications.md, with a stand-in for Firebase. */
class PushApiTest extends TicketingApiTest {
    private static String register(String token) {
        String fid = "installation_" + next();
        post(token, "/v1/push_targets", body("fid", fid)).expect(204);
        return fid;
    }

    private static List<JsonNode> pushesTo(String fid) {
        List<JsonNode> pushes = new ArrayList<>();
        for (FakeServices.Received push : TestServer.SERVICES.pushes) {
            try {
                JsonNode message = Json.MAPPER.readTree(push.body()).get("message");
                if (message.get("fid").asText().equals(fid)) {
                    pushes.add(message);
                }
            } catch (JsonProcessingException exception) {
                throw new AssertionError(exception);
            }
        }
        return pushes;
    }

    private static long countTargets(String fid) {
        return DATABASE.findExactlyOne(
                row -> row.number("total"),
                "SELECT count(*) AS total FROM push_targets WHERE firebase_installation_id = $1", fid);
    }

    /** Something only mechanics and owners hear about. */
    private void createLowStock() {
        String part = post(owner, "/v1/spare_parts", body(
                "sku", "P" + next(), "name", "Kampas rem " + next(), "unit", "pcs", "minimum_quantity", 5))
                .expect(201).id();
        String movements = "/v1/spare_parts/" + part + "/movements";
        post(owner, movements, body("movement_type", "purchase", "quantity", 5, "unit_cost", 1)).expect(201);
        post(owner, movements, body("movement_type", "adjustment", "quantity", -1, "note", "rusak")).expect(201);
    }

    @Test
    @DisplayName("PSH-01, NTF-03: a driver hears about their own trip, and nobody else does")
    void personalPush() {
        String driverId = createDriver();
        String driver = signInAs(Role.DRIVER, driverId);
        String fid = register(driver);
        String otherFid = register(signInAs(Role.DRIVER, createDriver()));
        String trip = createTrip(driverId);
        eventually("the driver gets it", () -> pushesTo(fid).size() == 1);
        JsonNode message = pushesTo(fid).getFirst();
        assertTrue(message.at("/notification/title").asText().startsWith("Tugas baru: "));
        assertEquals("trip_assigned", message.at("/data/kind").asText());
        assertEquals(trip, message.at("/data/record_id").asText());
        assertEquals("Bearer google-token", TestServer.SERVICES.pushes.getLast().authorization());
        assertEquals(1, get(driver, "/v1/notifications").expect(200).get("total").asInt());

        post(ticketing, "/v1/trips/" + trip + "/cancel", body("reason", "longsor")).expect(200);
        eventually("the cancellation too", () -> pushesTo(fid).size() == 2);
        assertEquals(List.of(), pushesTo(otherFid));
        assertFalse(get(owner, "/v1/notifications?limit=100").raw().contains("\"trip_assigned\""));
    }

    @Test
    @DisplayName("PSH-01: a role's push reaches its people and the owners")
    void rolePush() {
        String mechanicFid = register(signInAs(Role.MECHANIC, null));
        String ownerFid = register(signInAs(Role.OWNER, null));
        String hrFid = register(signInAs(Role.HR, null));
        createLowStock();
        eventually("both get it", () -> pushesTo(mechanicFid).size() == 1 && pushesTo(ownerFid).size() == 1);
        assertEquals(List.of(), pushesTo(hrFid));
    }

    @Test
    @DisplayName("PSH-02: a browser belongs to its last sign-in, and signing out ends it")
    void targetsFollowTheSignIn() {
        String first = signInAs(Role.MECHANIC, null);
        String second = signInAs(Role.MECHANIC, null);
        String fid = register(first);
        post(second, "/v1/push_targets", body("fid", fid)).expect(204);
        delete(first, "/v1/push_targets/" + fid).expect(204);
        assertEquals(1, countTargets(fid));
        delete(second, "/v1/users/sign_out").expect(204);
        assertEquals(0, countTargets(fid));
        post(first, "/v1/push_targets", body("fid", "x")).expect(400, "fid");
    }

    @Test
    @DisplayName("PSH-03, PSH-04: a browser that is gone is forgotten, and trouble with one doesn't stop the others")
    void goneAndBroken() {
        String mechanic = signInAs(Role.MECHANIC, null);
        String gone = register(mechanic);
        String broken = register(mechanic);
        String working = register(mechanic);
        TestServer.SERVICES.goneInstallations.add(gone);
        TestServer.SERVICES.brokenInstallations.add(broken);
        createLowStock();
        eventually("the working one gets it", () -> pushesTo(working).size() == 1);
        eventually("the gone one is forgotten", () -> countTargets(gone) == 0);
        assertEquals(1, countTargets(broken));
        CLOCK.advance(Event.retryDelay(1));
        createLowStock();
        eventually("the next one arrives", () -> pushesTo(working).size() == 2);
        assertEquals(1, pushesTo(gone).size());
    }

    @Test
    @DisplayName("NTF-03: HR hears of a request for leave, and the employee of the decision")
    void leaves() {
        String employee = createEmployee("office");
        String me = signInAs(Role.DRIVER, employee);
        String hr = signInAs(Role.HR, null);
        String leave = post(me, "/v1/leaves/mine", body(
                "leave_type", "annual", "starts_on", "2027-06-07", "ends_on", "2027-06-08", "reason", "acara keluarga"))
                .expect(201).id();
        assertTrue(get(hr, "/v1/notifications?limit=100").raw().contains("7 Juni 2027 sampai 8 Juni 2027: acara"));
        post(hr, "/v1/leaves/" + leave + "/approve", null).expect(200);
        assertEquals("Cuti Anda disetujui",
                get(me, "/v1/notifications").expect(200).rows().get(0).get("title").asText());
    }

    @Test
    @DisplayName("an app from an allowed address may call the API, another one not")
    void cors() throws Exception {
        assertEquals("http://app.test", allowedOrigin("http://app.test"));
        assertNull(allowedOrigin("http://evil.test"));
        get(ticketing, "/v1/features").expect(200);
        assertTrue(get(ticketing, "/v1/features").get("online_payments").asBoolean());
    }

    private static String allowedOrigin(String origin) throws Exception {
        try (java.net.Socket socket = new java.net.Socket("localhost", TestServer.APPLICATION.port())) {
            socket.getOutputStream().write(("OPTIONS /v1/buses HTTP/1.1\r\nHost: localhost\r\nOrigin: " + origin
                    + "\r\nAccess-Control-Request-Method: GET\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            String answer = new String(socket.getInputStream().readAllBytes(), StandardCharsets.US_ASCII);
            return answer.lines()
                    .filter(line -> line.toLowerCase(Locale.ROOT).startsWith("access-control-allow-origin: "))
                    .map(line -> line.substring("access-control-allow-origin: ".length()))
                    .findFirst().orElse(null);
        }
    }
}
