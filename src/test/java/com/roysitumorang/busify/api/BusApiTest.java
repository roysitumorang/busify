package com.roysitumorang.busify.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.roysitumorang.busify.models.Role;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** docs/specs/03-bus-assets.md, through the API. */
class BusApiTest extends CompanyApiTest {
    private String busType;

    @BeforeAll
    void createMasterData() {
        busType = createBusType();
    }

    @Test
    @DisplayName("AST-01: plate, fleet, chassis and engine number belong to one bus")
    void numbersAreUnique() {
        Map<String, Object> bus = bus(busType);
        Answer created = post(owner, "/v1/buses", bus).expect(201);
        assertEquals("active", created.get("status").asText());
        post(owner, "/v1/buses", with(bus(busType), "registration_number",
                ((String) bus.get("registration_number")).toLowerCase())).expect(422, "registration number");
        post(owner, "/v1/buses", with(bus(busType), "fleet_number", bus.get("fleet_number"))).expect(422, "fleet number");
        post(owner, "/v1/buses", with(bus(busType), "chassis_number", bus.get("chassis_number"))).expect(422, "chassis");
        post(owner, "/v1/buses", with(bus(busType), "engine_number", bus.get("engine_number"))).expect(422, "engine");
    }

    @Test
    @DisplayName("AST-02: an odometer never goes back")
    void odometerOnlyGrows() {
        String bus = createBusWithoutDocuments(busType);
        post(owner, "/v1/buses/" + bus + "/odometer_readings", body("reading_km", 1500)).expect(201);
        post(owner, "/v1/buses/" + bus + "/odometer_readings", body("reading_km", 1499)).expect(422, "already shows 1500 km");
        assertEquals(1500, get(owner, "/v1/buses/" + bus).get("odometer_km").asInt());
        assertEquals(1, get(owner, "/v1/buses/" + bus + "/odometer_readings").get("total").asInt());
    }

    @Test
    @DisplayName("AST-03: a bus with plans can't retire, change its type or go")
    void plannedBusStays() {
        Map<String, Object> body = bus(busType);
        String bus = post(owner, "/v1/buses", body).expect(201).id();
        String workOrder = post(owner, "/v1/work_orders", body(
                "bus_id", bus, "work_type", "repair", "description", "Brakes",
                "planned_start_at", "2027-06-10T08:00:00+07:00", "planned_end_at", "2027-06-10T12:00:00+07:00"))
                .expect(201).get("work_order").get("id").asText();
        put(owner, "/v1/buses/" + bus, with(body, "status", "retired")).expect(422, "work order planned");
        put(owner, "/v1/buses/" + bus, with(body, "status", "active", "bus_type_id", createBusType())).expect(422);
        put(owner, "/v1/buses/" + bus, with(body, "status", "active", "brand", "Mercedes-Benz")).expect(200);
        delete(owner, "/v1/buses/" + bus).expect(422);
        post(owner, "/v1/work_orders/" + workOrder + "/cancel", body("reason", "not needed")).expect(200);
        put(owner, "/v1/buses/" + bus, with(body, "status", "retired")).expect(200);
        delete(owner, "/v1/buses/" + bus).expect(204);
    }

    @Test
    @DisplayName("NTF-01: a document that expires soon is reported once, and a renewal ends it")
    void expiringDocumentsAreReported() {
        String bus = createBusWithoutDocuments(busType);
        addDocument(bus, "kir", TODAY.plusDays(20));
        addDocument(bus, "stnk", TODAY.plusDays(200));
        String plate = get(owner, "/v1/buses/" + bus).get("registration_number").asText();
        TestServer.APPLICATION.remind();
        TestServer.APPLICATION.remind();
        String mechanic = signInAs(Role.MECHANIC, null);
        assertEquals(1, countNotifications(mechanic, "KIR bus " + plate));
        assertEquals(0, countNotifications(mechanic, "STNK bus " + plate));
        assertEquals(0, countNotifications(signInAs(Role.HR, null), "KIR bus " + plate));

        String path = "/v1/bus_documents?expires_until=" + TODAY.plusDays(30);
        assertTrue(get(owner, path).raw().contains(plate));
        addDocument(bus, "kir", TODAY.plusDays(400));
        assertFalse(get(owner, path).raw().contains(plate));
        assertEquals(2, get(owner, "/v1/buses/" + bus + "/documents").data().findValues("document_type").stream()
                .filter(type -> type.asText().equals("kir")).count());
    }

    private static long countNotifications(String token, String text) {
        long count = 0;
        for (JsonNode row : get(token, "/v1/notifications?limit=100").expect(200).rows()) {
            count += row.get("title").asText().contains(text) ? 1 : 0;
        }
        return count;
    }

    @Test
    @DisplayName("NTF-02: a notification is read by its role only")
    void notificationsAreReadByTheirRole() {
        addDocument(createBusWithoutDocuments(busType), "insurance", TODAY.plusDays(3));
        TestServer.APPLICATION.remind();
        String mechanic = signInAs(Role.MECHANIC, null);
        Answer unread = get(mechanic, "/v1/notifications?unread=true").expect(200);
        String id = unread.rows().get(0).get("id").asText();
        post(signInAs(Role.HR, null), "/v1/notifications/" + id + "/read", null).expect(404);
        post(mechanic, "/v1/notifications/" + id + "/read", null).expect(204);
        assertEquals(
                unread.get("total").asInt() - 1,
                get(mechanic, "/v1/notifications?unread=true").get("total").asInt());
    }
}
