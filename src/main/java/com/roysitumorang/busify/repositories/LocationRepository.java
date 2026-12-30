package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.City;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Province;
import com.roysitumorang.busify.models.Terminal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Tables provinces, cities and terminals. */
public final class LocationRepository {
    private static final String CITY_COLUMNS = """
            cities.id, cities.province_id, provinces.name AS province_name, cities.name
            , cities.created_at, cities.updated_at""";
    private static final String CITY_JOINS = "JOIN provinces ON provinces.id = cities.province_id";
    private static final String TERMINAL_COLUMNS = """
            terminals.id, terminals.city_id, cities.name AS city_name, terminals.name, terminals.address
            , terminals.created_at, terminals.updated_at""";
    private static final String TERMINAL_JOINS = "JOIN cities ON cities.id = terminals.city_id";

    private static final PageQuery PROVINCE_PAGE = new PageQuery(
            "provinces",
            "provinces.id, provinces.name, provinces.created_at, provinces.updated_at",
            "",
            "provinces.name, provinces.id");
    private static final PageQuery CITY_PAGE =
            new PageQuery("cities", CITY_COLUMNS, CITY_JOINS, "cities.name, cities.id");
    private static final PageQuery TERMINAL_PAGE =
            new PageQuery("terminals", TERMINAL_COLUMNS, TERMINAL_JOINS, "terminals.name, terminals.id");

    public Page<Province> findProvinces(SqlSession session, String keyword, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .add("provinces.deleted_at IS NULL")
                .addKeyword("provinces.name", keyword);
        return PROVINCE_PAGE.find(session, conditions, page, LocationRepository::mapProvince);
    }

    public Optional<Province> findProvince(SqlSession session, UUID id) {
        return session.findOne(
                LocationRepository::mapProvince,
                "SELECT id, name, created_at, updated_at FROM provinces WHERE id = $1 AND deleted_at IS NULL",
                id);
    }

    public UUID insertProvince(SqlSession session, Province.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO provinces (name, created_by, created_at, updated_by, updated_at)
                VALUES ($1, $2, $3, $2, $3)
                RETURNING id""",
                input.name(), createdBy, now);
    }

    public void updateProvince(SqlSession session, UUID id, Province.Input input, UUID updatedBy, Instant now) {
        session.execute(
                "UPDATE provinces SET name = $1, updated_by = $2, updated_at = $3 WHERE id = $4",
                input.name(), updatedBy, now, id);
    }

    public void deleteProvince(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "provinces", "province", id, deletedBy, now);
    }

    public Page<City> findCities(SqlSession session, City.Filter filter, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .add("cities.deleted_at IS NULL")
                .addIfPresent("cities.province_id = ?", filter.provinceId())
                .addKeyword("cities.name", filter.keyword());
        return CITY_PAGE.find(session, conditions, page, LocationRepository::mapCity);
    }

    public Optional<City> findCity(SqlSession session, UUID id) {
        return session.findOne(
                LocationRepository::mapCity,
                "SELECT " + CITY_COLUMNS + " FROM cities " + CITY_JOINS
                        + " WHERE cities.id = $1 AND cities.deleted_at IS NULL",
                id);
    }

    public UUID insertCity(SqlSession session, City.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO cities (province_id, name, created_by, created_at, updated_by, updated_at)
                VALUES ($1, $2, $3, $4, $3, $4)
                RETURNING id""",
                input.provinceId(), input.name(), createdBy, now);
    }

    public void updateCity(SqlSession session, UUID id, City.Input input, UUID updatedBy, Instant now) {
        session.execute(
                "UPDATE cities SET province_id = $1, name = $2, updated_by = $3, updated_at = $4 WHERE id = $5",
                input.provinceId(), input.name(), updatedBy, now, id);
    }

    public void deleteCity(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "cities", "city", id, deletedBy, now);
    }

    public Page<Terminal> findTerminals(SqlSession session, Terminal.Filter filter, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .add("terminals.deleted_at IS NULL")
                .addIfPresent("terminals.city_id = ?", filter.cityId())
                .addKeyword("terminals.name", filter.keyword());
        return TERMINAL_PAGE.find(session, conditions, page, LocationRepository::mapTerminal);
    }

    public Optional<Terminal> findTerminal(SqlSession session, UUID id) {
        return session.findOne(
                LocationRepository::mapTerminal,
                "SELECT " + TERMINAL_COLUMNS + " FROM terminals " + TERMINAL_JOINS
                        + " WHERE terminals.id = $1 AND terminals.deleted_at IS NULL",
                id);
    }

    public UUID insertTerminal(SqlSession session, Terminal.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO terminals (city_id, name, address, created_by, created_at, updated_by, updated_at)
                VALUES ($1, $2, $3, $4, $5, $4, $5)
                RETURNING id""",
                input.cityId(), input.name(), input.address(), createdBy, now);
    }

    public void updateTerminal(SqlSession session, UUID id, Terminal.Input input, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE terminals SET city_id = $1, name = $2, address = $3, updated_by = $4, updated_at = $5
                WHERE id = $6""",
                input.cityId(), input.name(), input.address(), updatedBy, now, id);
    }

    public void deleteTerminal(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "terminals", "terminal", id, deletedBy, now);
    }

    /** Whether something that still exists stands on this record: a deleted city must have no terminals, and so on. */
    public boolean hasCities(SqlSession session, UUID provinceId) {
        return exists(session, "SELECT id FROM cities WHERE province_id = $1 AND deleted_at IS NULL LIMIT 1", provinceId);
    }

    public boolean hasTerminals(SqlSession session, UUID cityId) {
        return exists(session, "SELECT id FROM terminals WHERE city_id = $1 AND deleted_at IS NULL LIMIT 1", cityId);
    }

    public boolean hasRoutes(SqlSession session, UUID terminalId) {
        return exists(
                session,
                """
                SELECT routes.id
                FROM route_stops
                JOIN routes ON routes.id = route_stops.route_id
                WHERE route_stops.terminal_id = $1 AND routes.deleted_at IS NULL
                LIMIT 1""",
                terminalId);
    }

    private static boolean exists(SqlSession session, String sql, UUID id) {
        return session.findOne(row -> row.uuid("id"), sql, id).isPresent();
    }

    private static Province mapProvince(ResultRow row) {
        return new Province(row.uuid("id"), row.text("name"), row.time("created_at"), row.time("updated_at"));
    }

    private static City mapCity(ResultRow row) {
        return new City(
                row.uuid("id"),
                row.uuid("province_id"),
                row.text("province_name"),
                row.text("name"),
                row.time("created_at"),
                row.time("updated_at"));
    }

    private static Terminal mapTerminal(ResultRow row) {
        return new Terminal(
                row.uuid("id"),
                row.uuid("city_id"),
                row.text("city_name"),
                row.text("name"),
                row.text("address"),
                row.time("created_at"),
                row.time("updated_at"));
    }
}
