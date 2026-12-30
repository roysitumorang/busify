package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.SparePart;
import com.roysitumorang.busify.models.SparePartMovement;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Tables spare_parts and spare_part_movements. */
public final class SparePartRepository {
    private static final String COLUMNS = """
            spare_parts.id, spare_parts.sku, spare_parts.name, spare_parts.unit, spare_parts.stock_quantity
            , spare_parts.minimum_quantity, spare_parts.average_cost, spare_parts.created_at
            , spare_parts.updated_at""";
    private static final PageQuery PAGE = new PageQuery("spare_parts", COLUMNS, "", "spare_parts.name, spare_parts.id");

    private static final String MOVEMENT_COLUMNS = """
            spare_part_movements.id, spare_part_movements.spare_part_id, spare_parts.name AS spare_part_name
            , spare_part_movements.movement_type, spare_part_movements.quantity, spare_part_movements.unit_cost
            , spare_part_movements.work_order_id, spare_part_movements.note, spare_part_movements.created_at""";
    private static final String MOVEMENT_JOINS =
            "JOIN spare_parts ON spare_parts.id = spare_part_movements.spare_part_id";
    private static final PageQuery MOVEMENT_PAGE = new PageQuery(
            "spare_part_movements", MOVEMENT_COLUMNS, MOVEMENT_JOINS, "spare_part_movements.id DESC");

    public Page<SparePart> findSpareParts(SqlSession session, String keyword, boolean onlyLow, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .add("spare_parts.deleted_at IS NULL")
                .addKeyword("spare_parts.name", keyword);
        if (onlyLow) {
            conditions.add("spare_parts.stock_quantity < spare_parts.minimum_quantity");
        }
        return PAGE.find(session, conditions, page, SparePartRepository::map);
    }

    public Optional<SparePart> findSparePart(SqlSession session, UUID id) {
        return session.findOne(
                SparePartRepository::map,
                "SELECT " + COLUMNS + " FROM spare_parts WHERE id = $1 AND deleted_at IS NULL",
                id);
    }

    /** Reads the part and makes other transactions that change its stock wait. */
    public Optional<SparePart> lockSparePart(SqlSession session, UUID id) {
        return session.findOne(
                SparePartRepository::map,
                "SELECT " + COLUMNS + " FROM spare_parts WHERE id = $1 AND deleted_at IS NULL FOR UPDATE",
                id);
    }

    public SparePart insert(SqlSession session, SparePart.Input input, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                SparePartRepository::map,
                """
                INSERT INTO spare_parts (sku, name, unit, minimum_quantity, created_by, created_at, updated_by, updated_at)
                VALUES ($1, $2, $3, $4, $5, $6, $5, $6)
                RETURNING """ + " " + COLUMNS,
                input.sku(), input.name(), input.unit(), input.minimumQuantity(), createdBy, now);
    }

    public Optional<SparePart> update(SqlSession session, UUID id, SparePart.Input input, UUID updatedBy, Instant now) {
        return session.findOne(
                SparePartRepository::map,
                """
                UPDATE spare_parts SET
                    sku = $1, name = $2, unit = $3, minimum_quantity = $4, updated_by = $5, updated_at = $6
                WHERE id = $7 AND deleted_at IS NULL
                RETURNING """ + " " + COLUMNS,
                input.sku(), input.name(), input.unit(), input.minimumQuantity(), updatedBy, now, id);
    }

    public void delete(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "spare_parts", "spare part", id, deletedBy, now);
    }

    /** Writes the movement and changes the stock with it. A stock below 0 breaks spare_parts_stock_quantity_check. */
    public void insertMovement(
            SqlSession session, UUID sparePartId, SparePartMovement.Input input, long averageCost, UUID createdBy, Instant now) {
        session.execute(
                "UPDATE spare_parts SET stock_quantity = stock_quantity + $1, average_cost = $2 WHERE id = $3",
                input.quantity(), averageCost, sparePartId);
        session.execute(
                """
                INSERT INTO spare_part_movements (
                    spare_part_id, movement_type, quantity, unit_cost, work_order_id, note, created_by, created_at
                ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8)""",
                sparePartId, input.movementType(), input.quantity(), input.unitCost(), input.workOrderId(),
                input.note(), createdBy, now);
    }

    public Page<SparePartMovement> findMovements(SqlSession session, UUID sparePartId, PageRequest page) {
        SqlConditions conditions = new SqlConditions().add("spare_part_movements.spare_part_id = ?", sparePartId);
        return MOVEMENT_PAGE.find(session, conditions, page, SparePartRepository::mapMovement);
    }

    public List<SparePartMovement> findMovementsOfWorkOrder(SqlSession session, UUID workOrderId) {
        return session.findAll(
                SparePartRepository::mapMovement,
                "SELECT " + MOVEMENT_COLUMNS + " FROM spare_part_movements " + MOVEMENT_JOINS
                        + " WHERE spare_part_movements.work_order_id = $1 ORDER BY spare_part_movements.id",
                workOrderId);
    }

    private static SparePart map(ResultRow row) {
        return new SparePart(
                row.uuid("id"),
                row.text("sku"),
                row.text("name"),
                row.text("unit"),
                row.integer("stock_quantity"),
                row.integer("minimum_quantity"),
                row.number("average_cost"),
                row.time("created_at"),
                row.time("updated_at"));
    }

    private static SparePartMovement mapMovement(ResultRow row) {
        return new SparePartMovement(
                row.uuid("id"),
                row.uuid("spare_part_id"),
                row.text("spare_part_name"),
                row.choice("movement_type", SparePartMovement.Type.class),
                row.integer("quantity"),
                row.number("unit_cost"),
                row.uuid("work_order_id"),
                row.text("note"),
                row.time("created_at"));
    }
}
