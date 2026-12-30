package com.roysitumorang.busify.api;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.roysitumorang.busify.models.Role;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** docs/specs/02-master-data.md, through the API. */
class MasterDataApiTest extends ApiTest {
    private String province(String name) {
        return post(owner, "/v1/provinces", body("name", name)).expect(201).id();
    }

    @Test
    @DisplayName("MST-01: what is still in use can't be deleted")
    void usedRecordsStay() {
        String province = province("Province " + next());
        String city = post(owner, "/v1/cities", body("province_id", province, "name", "Medan")).expect(201).id();
        String terminal = post(owner, "/v1/terminals", body("city_id", city, "name", "Amplas")).expect(201).id();
        delete(owner, "/v1/provinces/" + province).expect(422, "still has cities");
        delete(owner, "/v1/cities/" + city).expect(422, "still has terminals");
        delete(owner, "/v1/terminals/" + terminal).expect(204);
        delete(owner, "/v1/cities/" + city).expect(204);
        delete(owner, "/v1/provinces/" + province).expect(204);
        get(owner, "/v1/provinces/" + province).expect(404, "province not found");
        delete(owner, "/v1/provinces/" + province).expect(404);
    }

    @Test
    @DisplayName("MST-02: a name is unique whatever its case, and free again after a deletion")
    void namesAreUnique() {
        String name = "Sumatera " + next();
        String id = province(name);
        post(owner, "/v1/provinces", body("name", name.toUpperCase())).expect(422, "already exists");
        delete(owner, "/v1/provinces/" + id).expect(204);
        province(name);
    }

    @Test
    @DisplayName("lists: search, pages and limits")
    void listsHavePages() {
        String mark = "Paged" + next();
        for (int index = 1; index <= 5; index++) {
            province(mark + " " + index);
        }
        Answer second = get(owner, "/v1/provinces?q=" + mark.toLowerCase() + "&limit=2&page=2").expect(200);
        assertEquals(5, second.get("total").asInt());
        assertEquals(3, second.get("pages").asInt());
        assertEquals(mark + " 3", second.rows().get(0).get("name").asText());
        assertEquals(0, get(owner, "/v1/provinces?q=100%25").expect(200).get("total").asInt());
        get(owner, "/v1/provinces?limit=101").expect(400, "limit: must be 1 to 100");
        get(owner, "/v1/provinces?page=x").expect(400, "page: must be a whole number");
    }

    @Test
    @DisplayName("MST-03: a bus type's capacity comes from its seat plan")
    void capacityIsCounted() {
        Map<String, Object> type = body(
                "name", "Executive " + next(), "row_count", 8, "left_seats", 2, "right_seats", 2,
                "back_row_seats", 5, "removed_seats", List.of("8D", "8C"), "facilities", List.of("ac", "toilet"));
        Answer created = post(owner, "/v1/bus_types", type).expect(201);
        assertEquals(35, created.get("capacity").asInt());
        put(owner, "/v1/bus_types/" + created.id(), with(type, "removed_seats", List.of())).expect(200);
        assertEquals(37, get(owner, "/v1/bus_types/" + created.id()).get("capacity").asInt());
        post(owner, "/v1/bus_types", with(type, "removed_seats", List.of("9F"))).expect(400, "not in the seat plan: 9F");
        post(owner, "/v1/bus_types", with(type, "facilities", List.of("pool"))).expect(400, "facilities");
        delete(owner, "/v1/bus_types/" + created.id()).expect(204);
    }

    @Test
    @DisplayName("MST-05: only an owner changes the settings, and everyone signed in reads them")
    void settings() {
        String hr = signInAs(Role.HR, null);
        ObjectNode setting = (ObjectNode) get(hr, "/v1/setting").expect(200).data();
        put(hr, "/v1/setting", setting).expect(403);
        put(owner, "/v1/setting", setting.deepCopy().put("no_refund_hours", 25)).expect(400, "free_cancellation_hours");
        put(owner, "/v1/setting", setting.deepCopy().put("company_name", "PT Bus Kita")).expect(200);
        assertEquals("PT Bus Kita", get(hr, "/v1/setting").get("company_name").asText());
    }

    @Test
    @DisplayName("requests that can't be read answer 400, unknown routes 404")
    void badRequests() {
        post(owner, "/v1/provinces", "not json").expect(400, "must be a JSON object");
        post(owner, "/v1/cities", body("province_id", "x")).expect(400, "province_id: must be a uuid; name: is required");
        post(owner, "/v1/cities", body("province_id", UUID.randomUUID(), "name", "X")).expect(404, "province not found");
        get(owner, "/v1/provinces/not-a-uuid").expect(404);
        get(owner, "/v1/nothing").expect(404, "route GET /v1/nothing not found");
        get(null, "/ping").expect(200, "pong");
        get(null, "/health").expect(200);
    }
}
