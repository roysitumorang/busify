package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.models.Event;
import com.roysitumorang.busify.models.EventName;
import com.roysitumorang.busify.models.Notification;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.SparePart;
import com.roysitumorang.busify.models.SparePartMovement;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.SparePartRepository;
import com.roysitumorang.busify.repositories.SqlSession;
import java.util.List;
import java.util.UUID;

/** Spare parts and their stock. Rules: docs/specs/04-maintenance.md. */
public final class SparePartService {
    private final Database database;
    private final SparePartRepository sparePartRepository;
    private final EventService eventService;
    private final NotificationService notificationService;
    private final CompanyClock clock;

    public SparePartService(
            Database database,
            SparePartRepository sparePartRepository,
            EventService eventService,
            NotificationService notificationService,
            CompanyClock clock) {
        this.database = database;
        this.sparePartRepository = sparePartRepository;
        this.eventService = eventService;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    public Page<SparePart> findSpareParts(String keyword, boolean onlyLow, PageRequest page) {
        return sparePartRepository.findSpareParts(database, keyword, onlyLow, page);
    }

    public SparePart findSparePart(UUID id) {
        return sparePartRepository.findSparePart(database, id)
                .orElseThrow(() -> ApplicationException.notFound("spare part"));
    }

    public SparePart create(SparePart.Input input, UUID createdBy) {
        return sparePartRepository.insert(database, input, createdBy, clock.now());
    }

    public SparePart update(UUID id, SparePart.Input input, UUID updatedBy) {
        return sparePartRepository.update(database, id, input, updatedBy, clock.now())
                .orElseThrow(() -> ApplicationException.notFound("spare part"));
    }

    public void delete(UUID id, UUID deletedBy) {
        if (findSparePart(id).stockQuantity() > 0) {
            throw ApplicationException.ruleBroken("the spare part still has stock");
        }
        sparePartRepository.delete(database, id, deletedBy, clock.now());
    }

    public Page<SparePartMovement> findMovements(UUID id, PageRequest page) {
        findSparePart(id);
        return sparePartRepository.findMovements(database, id, page);
    }

    /** A purchase, or an adjustment after counting the shelf. */
    public SparePart addMovement(UUID id, SparePartMovement.Input input, UUID createdBy) {
        database.inTransaction(transaction -> {
            SparePart part = lock(transaction, id);
            if (input.movementType() == SparePartMovement.Type.PURCHASE) {
                long averageCost = part.averageCostAfterPurchase(input.quantity(), input.unitCost());
                sparePartRepository.insertMovement(transaction, id, input, averageCost, createdBy, clock.now());
            } else {
                move(transaction, part, input.movementType(), input.quantity(), null, input.note(), createdBy);
            }
            return null;
        });
        return findSparePart(id);
    }

    /** MNT-04: takes parts for a work order at their average cost, and returns what they cost together. */
    public long use(SqlSession transaction, UUID id, int quantity, UUID workOrderId, UUID usedBy) {
        SparePart part = lock(transaction, id);
        // MNT-05
        if (part.stockQuantity() < quantity) {
            throw ApplicationException.ruleBroken(
                    "not enough stock of " + part.name() + ": " + part.stockQuantity() + " " + part.unit() + " left");
        }
        move(transaction, part, SparePartMovement.Type.USAGE, -quantity, workOrderId, null, usedBy);
        return Math.multiplyExact(part.averageCost(), (long) quantity);
    }

    /** MNT-07: puts the parts of a cancelled work order back. */
    public void returnPartsOf(SqlSession transaction, UUID workOrderId, UUID returnedBy) {
        for (SparePartMovement used : sparePartRepository.findMovementsOfWorkOrder(transaction, workOrderId)) {
            SparePart part = lock(transaction, used.sparePartId());
            move(transaction, part, SparePartMovement.Type.RETURN, -used.quantity(), workOrderId, null, returnedBy);
        }
    }

    public List<SparePartMovement> findMovementsOfWorkOrder(UUID workOrderId) {
        return sparePartRepository.findMovementsOfWorkOrder(database, workOrderId);
    }

    private SparePart lock(SqlSession transaction, UUID id) {
        return sparePartRepository.lockSparePart(transaction, id)
                .orElseThrow(() -> ApplicationException.notFound("spare part"));
    }

    /** Every movement but a purchase: the average cost stays. */
    private void move(
            SqlSession transaction,
            SparePart part,
            SparePartMovement.Type type,
            int quantity,
            UUID workOrderId,
            String note,
            UUID createdBy) {
        SparePartMovement.Input movement =
                new SparePartMovement.Input(type, quantity, part.averageCost(), workOrderId, note);
        sparePartRepository.insertMovement(
                transaction, part.id(), movement, part.averageCost(), createdBy, clock.now());
        if (part.fallsBelowMinimum(-quantity)) {
            eventService.publish(transaction, EventName.SPARE_PART_LOW, part.id());
        }
    }

    /** MNT-09: handles the event spare_part.low. */
    public void notifyLowStock(SqlSession transaction, Event event) {
        SparePart part = sparePartRepository.findSparePart(transaction, event.recordId()).orElse(null);
        if (part == null || part.stockQuantity() >= part.minimumQuantity()) {
            return;
        }
        notificationService.notifyOnce(transaction, Notification.Input.forRole(
                Role.MECHANIC,
                Notification.Kind.SPARE_PART_LOW,
                "Stok " + part.name() + " menipis",
                "Sisa " + part.stockQuantity() + " " + part.unit() + " " + part.name() + " (" + part.sku()
                        + "), batas minimum " + part.minimumQuantity() + ".",
                part.id(),
                event.id().toString()));
    }
}
