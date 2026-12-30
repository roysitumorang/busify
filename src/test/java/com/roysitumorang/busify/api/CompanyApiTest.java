package com.roysitumorang.busify.api;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Adds the records most tests need: a bus that may drive, employees who may drive it, and a route with fares. */
abstract class CompanyApiTest extends ApiTest {
    protected static final LocalDate TODAY = LocalDate.of(2027, 6, 2);

    /** 2 + 2 seats in 3 rows: 1A to 3D. */
    protected String createBusType() {
        return post(owner, "/v1/bus_types", body(
                "name", "Type " + next(), "row_count", 3, "left_seats", 2, "right_seats", 2, "back_row_seats", 0,
                "facilities", List.of("ac"))).expect(201).id();
    }

    protected Map<String, Object> bus(String busTypeId) {
        int number = next();
        return body(
                "bus_type_id", busTypeId, "registration_number", "BK " + number + " AA", "fleet_number", "F" + number,
                "brand", "Hino", "chassis_number", "CH" + number, "engine_number", "EN" + number,
                "manufacture_year", 2024, "odometer_km", 1000);
    }

    protected String createBusWithoutDocuments(String busTypeId) {
        return post(owner, "/v1/buses", bus(busTypeId)).expect(201).id();
    }

    protected void addDocument(String busId, String type, LocalDate expiresOn) {
        post(owner, "/v1/buses/" + busId + "/documents", body(
                "document_type", type, "document_number", "DOC" + next(), "issued_on", "2026-01-01",
                "expires_on", expiresOn)).expect(201);
    }

    /** A bus with papers until the end of 2028. */
    protected String createBus(String busTypeId) {
        String id = createBusWithoutDocuments(busTypeId);
        for (String type : List.of("stnk", "kir", "insurance")) {
            addDocument(id, type, LocalDate.of(2028, 12, 31));
        }
        return id;
    }

    protected String createPosition(String jobType) {
        return post(owner, "/v1/positions", body("name", jobType + " " + next(), "job_type", jobType))
                .expect(201).id();
    }

    protected Map<String, Object> employee(String positionId) {
        int number = next();
        return body(
                "position_id", positionId, "employee_number", "E" + number, "full_name", "Employee " + number,
                "national_id_number", String.format("%016d", number), "birth_date", "1990-01-31",
                "phone", "0812000" + number, "joined_on", "2026-01-01");
    }

    protected String createEmployee(String jobType) {
        return post(owner, "/v1/employees", employee(createPosition(jobType))).expect(201).id();
    }

    /** A driver with a B1 Umum licence until the end of 2028. */
    protected String createDriver() {
        String id = createEmployee("driver");
        addLicence(id, "b1_umum", LocalDate.of(2028, 12, 31));
        return id;
    }

    protected void addLicence(String employeeId, String licenceClass, LocalDate expiresOn) {
        post(owner, "/v1/employees/" + employeeId + "/driving_licences", body(
                "licence_class", licenceClass, "licence_number", "SIM" + next(), "expires_on", expiresOn)).expect(201);
    }

    protected String createCity() {
        String province = post(owner, "/v1/provinces", body("name", "Province " + next())).expect(201).id();
        return post(owner, "/v1/cities", body("province_id", province, "name", "City " + next())).expect(201).id();
    }

    protected String createTerminal(String cityId) {
        return post(owner, "/v1/terminals", body("city_id", cityId, "name", "Terminal " + next())).expect(201).id();
    }

    /** Three stops: 0 km, 100 km after 2 hours, 300 km after 6 hours. */
    protected Map<String, Object> route(String firstCity, String secondCity, String thirdCity) {
        return body("code", "R" + next(), "name", "Route " + next(), "stops", List.of(
                body("terminal_id", createTerminal(firstCity), "distance_km", 0, "minutes_from_start", 0),
                body("terminal_id", createTerminal(secondCity), "distance_km", 100, "minutes_from_start", 120),
                body("terminal_id", createTerminal(thirdCity), "distance_km", 300, "minutes_from_start", 360)));
    }

    protected String createRoute() {
        return post(owner, "/v1/routes", route(createCity(), createCity(), createCity())).expect(201).id();
    }

    protected void addFare(String routeId, String busTypeId, int fromStop, int toStop, long price) {
        post(owner, "/v1/routes/" + routeId + "/fares", body(
                "bus_type_id", busTypeId, "from_stop", fromStop, "to_stop", toStop, "price", price,
                "valid_from", "2027-01-01")).expect(201);
    }

    protected Map<String, Object> trip(String routeId, String busId, String driverId, String departureAt) {
        return body("route_id", routeId, "bus_id", busId, "departure_at", departureAt,
                "crew", List.of(body("employee_id", driverId, "duty", "driver")));
    }
}
