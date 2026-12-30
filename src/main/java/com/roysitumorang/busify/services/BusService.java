package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.helper.IndonesianText;
import com.roysitumorang.busify.models.Bus;
import com.roysitumorang.busify.models.BusDocument;
import com.roysitumorang.busify.models.Notification;
import com.roysitumorang.busify.models.OdometerReading;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.repositories.BusRepository;
import com.roysitumorang.busify.repositories.CalendarRepository;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.SettingRepository;
import com.roysitumorang.busify.repositories.SqlSession;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Buses, their documents and their odometers. Rules: docs/specs/03-bus-assets.md. */
public final class BusService {
    private final Database database;
    private final BusRepository busRepository;
    private final CalendarRepository calendarRepository;
    private final BusTypeService busTypeService;
    private final SettingRepository settingRepository;
    private final NotificationService notificationService;
    private final CompanyClock clock;

    public BusService(
            Database database,
            BusRepository busRepository,
            CalendarRepository calendarRepository,
            BusTypeService busTypeService,
            SettingRepository settingRepository,
            NotificationService notificationService,
            CompanyClock clock) {
        this.database = database;
        this.busRepository = busRepository;
        this.calendarRepository = calendarRepository;
        this.busTypeService = busTypeService;
        this.settingRepository = settingRepository;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    public Page<Bus> findBuses(Bus.Filter filter, PageRequest page) {
        return busRepository.findBuses(database, filter, page);
    }

    public Bus findBus(UUID id) {
        return busRepository.findBus(database, id).orElseThrow(() -> ApplicationException.notFound("bus"));
    }

    public Bus create(Bus.Input input, UUID createdBy) {
        busTypeService.findBusType(input.busTypeId());
        return findBus(busRepository.insert(database, input, createdBy, clock.now()));
    }

    public Bus update(UUID id, Bus.Input input, UUID updatedBy) {
        busTypeService.findBusType(input.busTypeId());
        database.inTransaction(transaction -> {
            Bus bus = busRepository.lockBus(transaction, id).orElseThrow(() -> ApplicationException.notFound("bus"));
            boolean retires = bus.status() == Bus.Status.ACTIVE && input.status() == Bus.Status.RETIRED;
            boolean changesType = !bus.busTypeId().equals(input.busTypeId());
            if (retires || changesType) {
                requireNoPlans(transaction, id);
            }
            busRepository.update(transaction, id, input, updatedBy, clock.now());
            return null;
        });
        return findBus(id);
    }

    public void delete(UUID id, UUID deletedBy) {
        database.inTransaction(transaction -> {
            busRepository.lockBus(transaction, id).orElseThrow(() -> ApplicationException.notFound("bus"));
            requireNoPlans(transaction, id);
            busRepository.delete(transaction, id, deletedBy, clock.now());
            return null;
        });
    }

    /** AST-03 */
    private void requireNoPlans(SqlSession transaction, UUID busId) {
        if (calendarRepository.isBusTakenAfter(transaction, busId, clock.now())) {
            throw ApplicationException.ruleBroken("the bus still has a trip or a work order planned");
        }
    }

    public Page<OdometerReading> findReadings(UUID busId, PageRequest page) {
        findBus(busId);
        return busRepository.findReadings(database, busId, page);
    }

    public Bus addReading(UUID busId, int readingKm, UUID createdBy) {
        database.inTransaction(transaction -> {
            recordOdometer(transaction, busId, readingKm, OdometerReading.Source.MANUAL, createdBy);
            return null;
        });
        return findBus(busId);
    }

    /** AST-02: an odometer never goes back. */
    public void recordOdometer(
            SqlSession transaction, UUID busId, int readingKm, OdometerReading.Source source, UUID createdBy) {
        Bus bus = busRepository.lockBus(transaction, busId).orElseThrow(() -> ApplicationException.notFound("bus"));
        if (readingKm < bus.odometerKm()) {
            throw ApplicationException.ruleBroken("the odometer already shows " + bus.odometerKm() + " km");
        }
        busRepository.insertReading(transaction, busId, readingKm, source, createdBy, clock.now());
    }

    /** AST-02: an arrived trip adds the length of its route. */
    public void addTripDistance(SqlSession transaction, UUID busId, int distanceKm) {
        Bus bus = busRepository.lockBus(transaction, busId).orElseThrow(() -> ApplicationException.notFound("bus"));
        busRepository.insertReading(
                transaction, busId, bus.odometerKm() + distanceKm, OdometerReading.Source.TRIP, null, clock.now());
    }

    public List<BusDocument> findDocumentsOfBus(UUID busId) {
        findBus(busId);
        return busRepository.findDocumentsOfBus(database, busId);
    }

    public List<BusDocument> findExpiringDocuments(LocalDate date) {
        return busRepository.findExpiring(database, date);
    }

    public BusDocument findDocument(UUID id) {
        return busRepository.findDocument(database, id)
                .orElseThrow(() -> ApplicationException.notFound("bus document"));
    }

    public BusDocument createDocument(UUID busId, BusDocument.Input input, UUID createdBy) {
        findBus(busId);
        return findDocument(busRepository.insertDocument(database, busId, input, createdBy, clock.now()));
    }

    public BusDocument updateDocument(UUID id, BusDocument.Input input, UUID updatedBy) {
        findDocument(id);
        busRepository.updateDocument(database, id, input, updatedBy, clock.now());
        return findDocument(id);
    }

    public void deleteDocument(UUID id, UUID deletedBy) {
        busRepository.deleteDocument(database, id, deletedBy, clock.now());
    }

    /** NTF-01: runs every day. */
    public void remindExpiringDocuments() {
        LocalDate until = clock.today().plusDays(settingRepository.find(database).reminderDays());
        for (BusDocument document : busRepository.findExpiring(database, until)) {
            String name = document.documentType().name().replace('_', ' ');
            notificationService.notifyOnce(Notification.Input.forRole(
                    Role.MECHANIC,
                    Notification.Kind.BUS_DOCUMENT_EXPIRING,
                    name + " bus " + document.registrationNumber() + " akan habis",
                    name + " nomor " + document.documentNumber() + " milik bus " + document.registrationNumber()
                            + " berlaku sampai " + IndonesianText.date(document.expiresOn()) + ".",
                    document.id(),
                    document.expiresOn().toString()));
        }
    }
}
