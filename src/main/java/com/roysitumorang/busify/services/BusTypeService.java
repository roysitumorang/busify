package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.models.BusType;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.repositories.BusTypeRepository;
import com.roysitumorang.busify.repositories.Database;
import java.util.UUID;

/** Bus types and their seat plans. Rules: docs/specs/02-master-data.md. */
public final class BusTypeService {
    private final Database database;
    private final BusTypeRepository busTypeRepository;
    private final CompanyClock clock;

    public BusTypeService(Database database, BusTypeRepository busTypeRepository, CompanyClock clock) {
        this.database = database;
        this.busTypeRepository = busTypeRepository;
        this.clock = clock;
    }

    public Page<BusType> findBusTypes(String keyword, PageRequest page) {
        return busTypeRepository.findBusTypes(database, keyword, page);
    }

    public BusType findBusType(UUID id) {
        return busTypeRepository.findBusType(database, id)
                .orElseThrow(() -> ApplicationException.notFound("bus type"));
    }

    public BusType create(BusType.Input input, UUID createdBy) {
        return busTypeRepository.insert(database, input, createdBy, clock.now());
    }

    public BusType update(UUID id, BusType.Input input, UUID updatedBy) {
        BusType busType = findBusType(id);
        // MST-04: tickets name a seat of the plan, so the plan of sold trips can't change
        if (!busType.seatPlan().equals(input.seatPlan()) && busTypeRepository.hasTrips(database, id)) {
            throw ApplicationException.ruleBroken(
                    "the seat plan can't change once the bus type has trips, make a new bus type instead");
        }
        return busTypeRepository.update(database, id, input, updatedBy, clock.now());
    }

    public void delete(UUID id, UUID deletedBy) {
        // MST-01
        if (busTypeRepository.hasBuses(database, id)) {
            throw ApplicationException.ruleBroken("the bus type still has buses");
        }
        busTypeRepository.delete(database, id, deletedBy, clock.now());
    }
}
