package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.Bus;
import com.roysitumorang.busify.models.BusDocument;
import com.roysitumorang.busify.models.OdometerReading;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Tables buses, bus_documents and odometer_readings. */
public final class BusRepository {
    private static final String COLUMNS = """
            buses.id, buses.bus_type_id, bus_types.name AS bus_type_name, buses.registration_number
            , buses.fleet_number, buses.brand, buses.chassis_number, buses.engine_number, buses.manufacture_year
            , buses.purchased_on, buses.purchase_price, buses.status, buses.odometer_km, buses.created_at
            , buses.updated_at""";
    private static final String JOINS = "JOIN bus_types ON bus_types.id = buses.bus_type_id";
    private static final PageQuery PAGE = new PageQuery("buses", COLUMNS, JOINS, "buses.fleet_number, buses.id");

    private static final String DOCUMENT_COLUMNS = """
            bus_documents.id, bus_documents.bus_id, buses.registration_number, bus_documents.document_type
            , bus_documents.document_number, bus_documents.issued_on, bus_documents.expires_on
            , bus_documents.created_at, bus_documents.updated_at""";
    private static final String DOCUMENT_JOINS = "JOIN buses ON buses.id = bus_documents.bus_id";

    private static final PageQuery READING_PAGE = new PageQuery(
            "odometer_readings",
            """
            odometer_readings.id, odometer_readings.bus_id, odometer_readings.reading_km, odometer_readings.source
            , odometer_readings.created_by, odometer_readings.created_at""",
            "",
            "odometer_readings.id DESC");

    public Page<Bus> findBuses(SqlSession session, Bus.Filter filter, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .add("buses.deleted_at IS NULL")
                .addIfPresent("buses.bus_type_id = ?", filter.busTypeId())
                .addIfPresent("buses.status = ?", filter.status())
                .addKeyword("buses.registration_number", filter.keyword());
        return PAGE.find(session, conditions, page, BusRepository::map);
    }

    public Optional<Bus> findBus(SqlSession session, UUID id) {
        return session.findOne(
                BusRepository::map,
                "SELECT " + COLUMNS + " FROM buses " + JOINS + " WHERE buses.id = $1 AND buses.deleted_at IS NULL",
                id);
    }

    /** Reads the bus and makes other transactions that change it wait. */
    public Optional<Bus> lockBus(SqlSession session, UUID id) {
        return session.findOne(
                BusRepository::map,
                "SELECT " + COLUMNS + " FROM buses " + JOINS
                        + " WHERE buses.id = $1 AND buses.deleted_at IS NULL FOR UPDATE OF buses",
                id);
    }

    public UUID insert(SqlSession session, Bus.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO buses (
                    bus_type_id, registration_number, fleet_number, brand, chassis_number, engine_number
                    , manufacture_year, purchased_on, purchase_price, status, odometer_km
                    , created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $12, $13)
                RETURNING id""",
                input.busTypeId(), input.registrationNumber(), input.fleetNumber(), input.brand(),
                input.chassisNumber(), input.engineNumber(), input.manufactureYear(), input.purchasedOn(),
                input.purchasePrice(), input.status(), input.odometerKm(), createdBy, now);
    }

    public void update(SqlSession session, UUID id, Bus.Input input, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE buses SET
                    bus_type_id = $1, registration_number = $2, fleet_number = $3, brand = $4, chassis_number = $5
                    , engine_number = $6, manufacture_year = $7, purchased_on = $8, purchase_price = $9, status = $10
                    , updated_by = $11, updated_at = $12
                WHERE id = $13""",
                input.busTypeId(), input.registrationNumber(), input.fleetNumber(), input.brand(),
                input.chassisNumber(), input.engineNumber(), input.manufactureYear(), input.purchasedOn(),
                input.purchasePrice(), input.status(), updatedBy, now, id);
    }

    public void delete(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "buses", "bus", id, deletedBy, now);
    }

    /** Writes the reading and makes it the bus's odometer. */
    public void insertReading(
            SqlSession session, UUID busId, int readingKm, OdometerReading.Source source, UUID createdBy, Instant now) {
        session.execute(
                """
                INSERT INTO odometer_readings (bus_id, reading_km, source, created_by, created_at)
                VALUES ($1, $2, $3, $4, $5)""",
                busId, readingKm, source, createdBy, now);
        session.execute("UPDATE buses SET odometer_km = $1 WHERE id = $2", readingKm, busId);
    }

    public Page<OdometerReading> findReadings(SqlSession session, UUID busId, PageRequest page) {
        SqlConditions conditions = new SqlConditions().add("odometer_readings.bus_id = ?", busId);
        return READING_PAGE.find(session, conditions, page, row -> new OdometerReading(
                row.uuid("id"),
                row.uuid("bus_id"),
                row.integer("reading_km"),
                row.choice("source", OdometerReading.Source.class),
                row.uuid("created_by"),
                row.time("created_at")));
    }

    public List<BusDocument> findDocumentsOfBus(SqlSession session, UUID busId) {
        return session.findAll(
                BusRepository::mapDocument,
                "SELECT " + DOCUMENT_COLUMNS + " FROM bus_documents " + DOCUMENT_JOINS + """
                 WHERE bus_documents.bus_id = $1 AND bus_documents.deleted_at IS NULL
                ORDER BY bus_documents.document_type, bus_documents.expires_on DESC""",
                busId);
    }

    /** The latest expiry date of each type of document the bus has. */
    public Map<BusDocument.Type, LocalDate> findLatestExpiries(SqlSession session, UUID busId) {
        Map<BusDocument.Type, LocalDate> expiries = new HashMap<>();
        session.findAll(
                row -> expiries.put(row.choice("document_type", BusDocument.Type.class), row.date("expires_on")),
                """
                SELECT document_type, max(expires_on) AS expires_on
                FROM bus_documents
                WHERE bus_id = $1 AND deleted_at IS NULL
                GROUP BY document_type""",
                busId);
        return expiries;
    }

    /** The latest document of each type and active bus, when it expires on or before {@code date}. */
    public List<BusDocument> findExpiring(SqlSession session, LocalDate date) {
        return session.findAll(
                BusRepository::mapDocument,
                """
                WITH latest AS (
                    SELECT DISTINCT ON (bus_id, document_type) *
                    FROM bus_documents
                    WHERE deleted_at IS NULL
                    ORDER BY bus_id, document_type, expires_on DESC
                )
                SELECT latest.*, buses.registration_number
                FROM latest
                JOIN buses ON buses.id = latest.bus_id
                WHERE latest.expires_on <= $1 AND buses.status = 'active' AND buses.deleted_at IS NULL
                ORDER BY latest.expires_on, latest.id""",
                date);
    }

    public UUID insertDocument(SqlSession session, UUID busId, BusDocument.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                row -> row.uuid("id"),
                """
                INSERT INTO bus_documents (
                    bus_id, document_type, document_number, issued_on, expires_on
                    , created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, $3, $4, $5, $6, $7, $6, $7)
                RETURNING id""",
                busId, input.documentType(), input.documentNumber(), input.issuedOn(), input.expiresOn(), createdBy, now);
    }

    public Optional<BusDocument> findDocument(SqlSession session, UUID id) {
        return session.findOne(
                BusRepository::mapDocument,
                "SELECT " + DOCUMENT_COLUMNS + " FROM bus_documents " + DOCUMENT_JOINS
                        + " WHERE bus_documents.id = $1 AND bus_documents.deleted_at IS NULL",
                id);
    }

    public void updateDocument(SqlSession session, UUID id, BusDocument.Input input, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE bus_documents SET
                    document_type = $1, document_number = $2, issued_on = $3, expires_on = $4
                    , updated_by = $5, updated_at = $6
                WHERE id = $7""",
                input.documentType(), input.documentNumber(), input.issuedOn(), input.expiresOn(), updatedBy, now, id);
    }

    public void deleteDocument(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "bus_documents", "bus document", id, deletedBy, now);
    }

    private static Bus map(ResultRow row) {
        return new Bus(
                row.uuid("id"),
                row.uuid("bus_type_id"),
                row.text("bus_type_name"),
                row.text("registration_number"),
                row.text("fleet_number"),
                row.text("brand"),
                row.text("chassis_number"),
                row.text("engine_number"),
                row.integer("manufacture_year"),
                row.date("purchased_on"),
                row.optionalNumber("purchase_price"),
                row.choice("status", Bus.Status.class),
                row.integer("odometer_km"),
                row.time("created_at"),
                row.time("updated_at"));
    }

    private static BusDocument mapDocument(ResultRow row) {
        return new BusDocument(
                row.uuid("id"),
                row.uuid("bus_id"),
                row.text("registration_number"),
                row.choice("document_type", BusDocument.Type.class),
                row.text("document_number"),
                row.date("issued_on"),
                row.date("expires_on"),
                row.time("created_at"),
                row.time("updated_at"));
    }
}
