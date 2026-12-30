package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.BusType;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.SeatPlan;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Table bus_types. */
public final class BusTypeRepository {
    private static final String COLUMNS = """
            bus_types.id, bus_types.name, bus_types.row_count, bus_types.left_seats, bus_types.right_seats
            , bus_types.back_row_seats, bus_types.removed_seats, bus_types.capacity, bus_types.facilities
            , bus_types.created_at, bus_types.updated_at""";
    private static final PageQuery PAGE = new PageQuery("bus_types", COLUMNS, "", "bus_types.name, bus_types.id");

    public Page<BusType> findBusTypes(SqlSession session, String keyword, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .add("bus_types.deleted_at IS NULL")
                .addKeyword("bus_types.name", keyword);
        return PAGE.find(session, conditions, page, BusTypeRepository::map);
    }

    public Optional<BusType> findBusType(SqlSession session, UUID id) {
        return session.findOne(
                BusTypeRepository::map,
                "SELECT " + COLUMNS + " FROM bus_types WHERE id = $1 AND deleted_at IS NULL",
                id);
    }

    public BusType insert(SqlSession session, BusType.Input input, UUID createdBy, Instant now) {
        SeatPlan plan = input.seatPlan();
        return session.findExactlyOne(
                BusTypeRepository::map,
                """
                INSERT INTO bus_types (
                    name, row_count, left_seats, right_seats, back_row_seats, removed_seats, capacity, facilities
                    , created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $9, $10)
                RETURNING """ + " " + COLUMNS,
                input.name(), plan.rowCount(), plan.leftSeats(), plan.rightSeats(), plan.backRowSeats(),
                plan.removedSeats(), plan.seatNumbers().size(), input.facilities(), createdBy, now);
    }

    public BusType update(SqlSession session, UUID id, BusType.Input input, UUID updatedBy, Instant now) {
        SeatPlan plan = input.seatPlan();
        return session.findExactlyOne(
                BusTypeRepository::map,
                """
                UPDATE bus_types SET
                    name = $1, row_count = $2, left_seats = $3, right_seats = $4, back_row_seats = $5
                    , removed_seats = $6, capacity = $7, facilities = $8, updated_by = $9, updated_at = $10
                WHERE id = $11
                RETURNING """ + " " + COLUMNS,
                input.name(), plan.rowCount(), plan.leftSeats(), plan.rightSeats(), plan.backRowSeats(),
                plan.removedSeats(), plan.seatNumbers().size(), input.facilities(), updatedBy, now, id);
    }

    public void delete(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "bus_types", "bus type", id, deletedBy, now);
    }

    public boolean hasBuses(SqlSession session, UUID id) {
        return session.findOne(
                row -> true, "SELECT id FROM buses WHERE bus_type_id = $1 AND deleted_at IS NULL LIMIT 1", id)
                .isPresent();
    }

    public boolean hasTrips(SqlSession session, UUID id) {
        return session.findOne(row -> true, "SELECT id FROM trips WHERE bus_type_id = $1 LIMIT 1", id).isPresent();
    }

    private static BusType map(ResultRow row) {
        return new BusType(
                row.uuid("id"),
                row.text("name"),
                new SeatPlan(
                        row.integer("row_count"),
                        row.integer("left_seats"),
                        row.integer("right_seats"),
                        row.integer("back_row_seats"),
                        row.texts("removed_seats")),
                row.integer("capacity"),
                row.texts("facilities"),
                row.time("created_at"),
                row.time("updated_at"));
    }
}
