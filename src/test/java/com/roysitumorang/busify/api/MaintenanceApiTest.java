package com.roysitumorang.busify.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.roysitumorang.busify.models.Role;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** docs/specs/04-maintenance.md, through the API. */
class MaintenanceApiTest extends CompanyApiTest {
    private String busType;
    private String mechanic;

    @BeforeAll
    void createMasterData() {
        busType = createBusType();
        mechanic = signInAs(Role.MECHANIC, null);
    }

    private Map<String, Object> workOrder(String busId, String startAt, String endAt) {
        return body("bus_id", busId, "work_type", "service", "description", "Engine oil",
                "planned_start_at", startAt, "planned_end_at", endAt);
    }

    private String createWorkOrder(Map<String, Object> body) {
        return post(mechanic, "/v1/work_orders", body).expect(201).get("work_order").get("id").asText();
    }

    private String createPart(int minimum) {
        return post(mechanic, "/v1/spare_parts", body(
                "sku", "SKU" + next(), "name", "Oil filter " + next(), "unit", "pcs", "minimum_quantity", minimum))
                .expect(201).id();
    }

    private Answer purchase(String partId, int quantity, long unitCost) {
        return post(mechanic, "/v1/spare_parts/" + partId + "/movements", body(
                "movement_type", "purchase", "quantity", quantity, "unit_cost", unitCost));
    }

    @Test
    @DisplayName("MNT-01, MNT-06: completing a service restarts its schedule and costs what it used")
    void serviceFromStartToEnd() {
        CLOCK.set(TestServer.START);
        String bus = createBusWithoutDocuments(busType);
        String schedule = post(mechanic, "/v1/buses/" + bus + "/service_schedules", body(
                "name", "Engine oil", "interval_km", 5000, "interval_days", 180, "last_service_km", 0,
                "last_service_on", "2026-12-01")).expect(201).id();
        Answer schedules = get(mechanic, "/v1/buses/" + bus + "/service_schedules").expect(200);
        assertEquals("overdue", schedules.data().get(0).get("due").asText());
        assertTrue(get(mechanic, "/v1/service_schedules/due").expect(200).raw().contains(schedule));

        String part = createPart(0);
        purchase(part, 10, 50_000).expect(201);
        String id = createWorkOrder(with(
                workOrder(bus, "2027-06-02T09:00:00+07:00", "2027-06-02T17:00:00+07:00"),
                "service_schedule_id", schedule, "mechanic_id", createEmployee("mechanic")));
        CLOCK.set(Instant.parse("2027-06-02T02:00:00Z"));
        post(mechanic, "/v1/work_orders/" + id + "/start", null).expect(200);
        post(mechanic, "/v1/work_orders/" + id + "/parts", body("spare_part_id", part, "quantity", 2)).expect(200);
        CLOCK.advance(Duration.ofHours(2));
        JsonNode done = post(mechanic, "/v1/work_orders/" + id + "/complete", body(
                "odometer_km", 1200, "labor_cost", 150_000)).expect(200).get("work_order");
        assertEquals(100_000, done.get("parts_cost").asLong());
        assertEquals(250_000, done.get("total_cost").asLong());

        JsonNode restarted = get(mechanic, "/v1/buses/" + bus + "/service_schedules").data().get(0);
        assertEquals("not_due", restarted.get("due").asText());
        assertEquals(6200, restarted.get("schedule").get("next_service_km").asInt());
        assertEquals("2027-11-29", restarted.get("schedule").get("next_service_on").asText());
        assertEquals(1200, get(owner, "/v1/buses/" + bus).get("odometer_km").asInt());
        assertEquals(8, get(mechanic, "/v1/spare_parts/" + part).get("stock_quantity").asInt());
        // finished early: the afternoon is free again
        createWorkOrder(workOrder(bus, "2027-06-02T14:00:00+07:00", "2027-06-02T16:00:00+07:00"));
        eventually("the cost is in the report", () -> {
            for (JsonNode row : get(mechanic, "/v1/reports/bus_costs?from=2027-06-01&until=2027-06-30").data()) {
                if (row.get("bus_id").asText().equals(bus)) {
                    return row.get("total_cost").asLong() == 250_000 && row.get("cost_per_km").isNull();
                }
            }
            return false;
        });
    }

    @Test
    @DisplayName("MNT-02: a bus is in one work order at a time")
    void workOrdersDontOverlap() {
        String bus = createBusWithoutDocuments(busType);
        createWorkOrder(workOrder(bus, "2027-07-01T08:00:00+07:00", "2027-07-01T12:00:00+07:00"));
        post(mechanic, "/v1/work_orders", workOrder(bus, "2027-07-01T11:59:00+07:00", "2027-07-01T15:00:00+07:00"))
                .expect(422, "another trip or a work order");
        String next = createWorkOrder(workOrder(bus, "2027-07-01T12:00:00+07:00", "2027-07-01T15:00:00+07:00"));
        put(mechanic, "/v1/work_orders/" + next + "/planned_time", body(
                "planned_start_at", "2027-07-01T10:00:00+07:00", "planned_end_at", "2027-07-01T15:00:00+07:00"))
                .expect(422, "another trip or a work order");
    }

    @Test
    @DisplayName("MNT-03, MNT-04, MNT-07: parts only while working, and a cancellation puts them back")
    void cancellingReturnsParts() {
        CLOCK.set(TestServer.START);
        String bus = createBusWithoutDocuments(busType);
        String part = createPart(0);
        purchase(part, 5, 10_000).expect(201);
        String id = createWorkOrder(workOrder(bus, "2027-06-02T07:00:00+07:00", "2027-06-02T12:00:00+07:00"));
        post(mechanic, "/v1/work_orders/" + id + "/parts", body("spare_part_id", part, "quantity", 1))
                .expect(422, "only while the work order is in progress");
        post(mechanic, "/v1/work_orders/" + id + "/complete", body("odometer_km", 1000, "labor_cost", 0))
                .expect(422, "planned can't become completed");
        post(mechanic, "/v1/work_orders/" + id + "/start", null).expect(200);
        post(mechanic, "/v1/work_orders/" + id + "/parts", body("spare_part_id", part, "quantity", 3)).expect(200);
        post(mechanic, "/v1/work_orders/" + id + "/parts", body("spare_part_id", part, "quantity", 3))
                .expect(422, "2 pcs left");
        Answer cancelled = post(mechanic, "/v1/work_orders/" + id + "/cancel", body("reason", "wrong bus")).expect(200);
        assertEquals(0, cancelled.get("work_order").get("total_cost").asLong());
        assertEquals(5, get(mechanic, "/v1/spare_parts/" + part).get("stock_quantity").asInt());
        post(mechanic, "/v1/work_orders/" + id + "/start", null).expect(422, "cancelled can't become in_progress");
    }

    @Test
    @DisplayName("MNT-05, MNT-08: the stock never goes below 0, and purchases move the average cost")
    void stock() {
        String part = createPart(0);
        purchase(part, 10, 1_000).expect(201);
        assertEquals(1_500, purchase(part, 10, 2_000).expect(201).get("average_cost").asLong());
        post(mechanic, "/v1/spare_parts/" + part + "/movements", body(
                "movement_type", "adjustment", "quantity", -21, "note", "counted")).expect(422, "not enough stock");
        post(mechanic, "/v1/spare_parts/" + part + "/movements", body(
                "movement_type", "adjustment", "quantity", -1)).expect(400, "note: is required");
        delete(mechanic, "/v1/spare_parts/" + part).expect(422, "still has stock");
        post(mechanic, "/v1/spare_parts/" + part + "/movements", body(
                "movement_type", "adjustment", "quantity", -20, "note", "counted")).expect(201);
        assertEquals(3, get(mechanic, "/v1/spare_parts/" + part + "/movements").get("total").asInt());
        delete(mechanic, "/v1/spare_parts/" + part).expect(204);
    }

    @Test
    @DisplayName("MNT-09: falling below the minimum tells the mechanics")
    void lowStockIsReported() {
        String part = createPart(5);
        purchase(part, 6, 1_000).expect(201);
        String name = get(mechanic, "/v1/spare_parts/" + part).get("name").asText();
        post(mechanic, "/v1/spare_parts/" + part + "/movements", body(
                "movement_type", "adjustment", "quantity", -2, "note", "damaged")).expect(201);
        eventually("the notification is there", () ->
                get(mechanic, "/v1/notifications?limit=100").raw().contains("Stok " + name + " menipis"));
        assertTrue(get(mechanic, "/v1/spare_parts?low=true&q=" + name.replace(" ", "%20")).get("total").asInt() == 1);
    }

    @Test
    @DisplayName("MNT-10: only a working mechanic is assigned")
    void onlyMechanicsRepair() {
        String bus = createBusWithoutDocuments(busType);
        post(mechanic, "/v1/work_orders", with(
                workOrder(bus, "2027-08-01T08:00:00+07:00", "2027-08-01T12:00:00+07:00"),
                "mechanic_id", createEmployee("driver"))).expect(422, "isn't a working mechanic");
    }
}
