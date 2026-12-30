package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.helper.IndonesianText;
import com.roysitumorang.busify.models.Bus;
import com.roysitumorang.busify.models.BusDocument;
import com.roysitumorang.busify.models.CurrentUser;
import com.roysitumorang.busify.models.DrivingLicence;
import com.roysitumorang.busify.models.Employee;
import com.roysitumorang.busify.models.EventName;
import com.roysitumorang.busify.models.Notification;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Position;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.Route;
import com.roysitumorang.busify.models.Trip;
import com.roysitumorang.busify.repositories.BusRepository;
import com.roysitumorang.busify.repositories.CalendarRepository;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.EmployeeRepository;
import com.roysitumorang.busify.repositories.MaintenanceRepository;
import com.roysitumorang.busify.repositories.RouteRepository;
import com.roysitumorang.busify.repositories.SettingRepository;
import com.roysitumorang.busify.repositories.SqlSession;
import com.roysitumorang.busify.repositories.TripRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Trips: a bus and a crew on a route. Rules: docs/specs/09-trips.md. This is where the three modules meet: a trip
 * needs a bus with valid documents that isn't in the workshop, and drivers with a licence who aren't on leave.
 */
public final class TripService {
    private final Database database;
    private final TripRepository tripRepository;
    private final RouteRepository routeRepository;
    private final BusRepository busRepository;
    private final EmployeeRepository employeeRepository;
    private final MaintenanceRepository maintenanceRepository;
    private final CalendarRepository calendarRepository;
    private final SettingRepository settingRepository;
    private final BookingService bookingService;
    private final NotificationService notificationService;
    private final EventService eventService;
    private final CompanyClock clock;

    public TripService(
            Database database,
            TripRepository tripRepository,
            RouteRepository routeRepository,
            BusRepository busRepository,
            EmployeeRepository employeeRepository,
            MaintenanceRepository maintenanceRepository,
            CalendarRepository calendarRepository,
            SettingRepository settingRepository,
            BookingService bookingService,
            NotificationService notificationService,
            EventService eventService,
            CompanyClock clock) {
        this.database = database;
        this.tripRepository = tripRepository;
        this.routeRepository = routeRepository;
        this.busRepository = busRepository;
        this.employeeRepository = employeeRepository;
        this.maintenanceRepository = maintenanceRepository;
        this.calendarRepository = calendarRepository;
        this.settingRepository = settingRepository;
        this.bookingService = bookingService;
        this.notificationService = notificationService;
        this.eventService = eventService;
        this.clock = clock;
    }

    public Page<Trip> findTrips(Trip.Filter filter, PageRequest page) {
        return tripRepository.findTrips(database, filter, page);
    }

    public Trip.Detail findTrip(UUID id) {
        Trip trip = tripRepository.findTrip(database, id).orElseThrow(() -> ApplicationException.notFound("trip"));
        Route route = routeRepository.findRoute(database, trip.routeId(), true).orElseThrow();
        return new Trip.Detail(trip, route.stops(), tripRepository.findCrew(database, id));
    }

    /** A driver only sees the trips they are on. */
    public void requireInCrew(UUID tripId, CurrentUser currentUser) {
        if (currentUser.role() == Role.DRIVER
                && !tripRepository.isInCrew(database, tripId, currentUser.requireEmployeeId())) {
            throw ApplicationException.notFound("trip");
        }
    }

    /** Journeys from city to city on a day that can still be booked. */
    public List<Trip.Offer> findOffers(UUID fromCityId, UUID toCityId, LocalDate date) {
        Instant startOfDay = clock.startOf(date);
        Instant from = clock.now().isAfter(startOfDay) ? clock.now() : startOfDay;
        return tripRepository.findOffers(
                database,
                fromCityId,
                toCityId,
                from,
                clock.startOf(date.plusDays(1)),
                startOfDay.minus(Duration.ofDays(7)));
    }

    public Trip.Detail create(Trip.Input input, UUID createdBy) {
        // TRP-01
        if (!input.departureAt().isAfter(clock.now())) {
            throw ApplicationException.ruleBroken("the departure must be in the future");
        }
        Route route = routeRepository.findRoute(database, input.routeId(), false)
                .orElseThrow(() -> ApplicationException.notFound("route"));
        Instant arrivalAt = input.departureAt().plus(Duration.ofMinutes(route.lastStop().minutesFromStart()));
        UUID id = database.inTransaction(transaction -> {
            Bus bus = requireBus(transaction, input.busId(), clock.dateOf(arrivalAt));
            UUID tripId = tripRepository.insert(
                    transaction,
                    input,
                    bus.busTypeId(),
                    arrivalAt,
                    clock.dateOf(input.departureAt()),
                    createdBy,
                    clock.now());
            assign(transaction, tripId, bus.id(), input.crew(), input.departureAt(), arrivalAt);
            return tripId;
        });
        return findTrip(id);
    }

    /** TRP-08: another bus of the same type, or another crew, for instance after a breakdown. */
    public Trip.Detail reassign(UUID id, Trip.Assignment assignment, UUID updatedBy) {
        database.inTransaction(transaction -> {
            Trip trip = lock(transaction, id);
            if (trip.status() != Trip.Status.SCHEDULED && trip.status() != Trip.Status.BOARDING) {
                throw ApplicationException.ruleBroken("the trip is already " + trip.status().value());
            }
            Bus bus = requireBus(transaction, assignment.busId(), clock.dateOf(trip.arrivalAt()));
            if (!bus.busTypeId().equals(trip.busTypeId())) {
                throw ApplicationException.ruleBroken(
                        "the new bus must be a " + trip.busTypeName() + " too, because seats are already on sale");
            }
            calendarRepository.releaseBus(transaction, id);
            calendarRepository.releaseEmployees(transaction, id);
            tripRepository.updateBus(transaction, id, bus.id(), updatedBy, clock.now());
            assign(transaction, id, bus.id(), assignment.crew(), trip.departureAt(), trip.arrivalAt());
            return null;
        });
        return findTrip(id);
    }

    /** TRP-02: an active bus with valid papers until it arrives. */
    private Bus requireBus(SqlSession transaction, UUID busId, LocalDate arrivalDate) {
        Bus bus = busRepository.lockBus(transaction, busId).orElseThrow(() -> ApplicationException.notFound("bus"));
        if (bus.status() != Bus.Status.ACTIVE) {
            throw ApplicationException.ruleBroken("the bus is retired");
        }
        List<BusDocument.Type> missing = BusDocument.missingOn(
                arrivalDate, busRepository.findLatestExpiries(transaction, busId));
        if (!missing.isEmpty()) {
            String names = missing.stream().map(BusDocument.Type::value).collect(Collectors.joining(", "));
            throw ApplicationException.ruleBroken("the bus has no valid " + names + " on " + arrivalDate);
        }
        return bus;
    }

    /** TRP-03 and TRP-04: PostgreSQL refuses a bus or an employee who is taken at that time. */
    private void assign(
            SqlSession transaction,
            UUID tripId,
            UUID busId,
            List<Trip.CrewInput> crew,
            Instant departureAt,
            Instant arrivalAt) {
        int turnaroundMinutes = settingRepository.find(transaction).busTurnaroundMinutes();
        calendarRepository.takeBus(
                transaction,
                busId,
                CalendarRepository.BusPurpose.TRIP,
                tripId,
                departureAt,
                arrivalAt.plus(Duration.ofMinutes(turnaroundMinutes)));
        for (Trip.CrewInput member : crew) {
            requireCrewMember(transaction, member, clock.dateOf(departureAt), clock.dateOf(arrivalAt));
        }
        tripRepository.replaceCrew(transaction, tripId, crew);
        for (Trip.CrewInput member : crew) {
            calendarRepository.takeEmployee(
                    transaction,
                    member.employeeId(),
                    CalendarRepository.EmployeePurpose.TRIP,
                    tripId,
                    departureAt,
                    arrivalAt);
        }
        // NTF-03
        Trip trip = tripRepository.findTrip(transaction, tripId).orElseThrow();
        for (Trip.CrewInput member : crew) {
            notificationService.notifyEmployee(
                    transaction,
                    member.employeeId(),
                    Notification.Kind.TRIP_ASSIGNED,
                    "Tugas baru: " + trip.routeName(),
                    describe(trip) + ".",
                    tripId,
                    "assigned");
        }
    }

    private String describe(Trip trip) {
        return trip.routeName() + ", bus " + trip.registrationNumber() + ", berangkat "
                + IndonesianText.dateTime(trip.departureAt(), clock.timeZone());
    }

    /** TRP-04: the right job, employed until the arrival, and for a driver a licence for a public bus. */
    private void requireCrewMember(
            SqlSession transaction, Trip.CrewInput member, LocalDate departureDate, LocalDate arrivalDate) {
        Employee employee = employeeRepository.findEmployee(transaction, member.employeeId())
                .orElseThrow(() -> ApplicationException.notFound("employee"));
        Position.JobType neededJob =
                member.duty() == Trip.Duty.DRIVER ? Position.JobType.DRIVER : Position.JobType.CONDUCTOR;
        if (employee.jobType() != neededJob) {
            throw ApplicationException.ruleBroken(employee.fullName() + " isn't a " + neededJob.value());
        }
        if (!employee.worksOn(departureDate) || !employee.worksOn(arrivalDate)) {
            throw ApplicationException.ruleBroken(employee.fullName() + " isn't employed on the days of the trip");
        }
        if (member.duty() == Trip.Duty.DRIVER
                && !DrivingLicence.allowBusOn(arrivalDate, employeeRepository.findLicences(transaction, employee.id()))) {
            throw ApplicationException.ruleBroken(
                    employee.fullName() + " has no valid B1 Umum or B2 Umum licence on " + arrivalDate);
        }
    }

    public Trip.Detail startBoarding(UUID id, UUID updatedBy) {
        database.inTransaction(transaction -> {
            lockForChange(transaction, id, Trip.Status.BOARDING);
            tripRepository.updateStatus(transaction, id, Trip.Status.BOARDING, updatedBy, clock.now());
            return null;
        });
        return findTrip(id);
    }

    /** TRP-06: the last look before the bus leaves. */
    public Trip.Detail depart(UUID id, UUID updatedBy) {
        database.inTransaction(transaction -> {
            Trip trip = lockForChange(transaction, id, Trip.Status.DEPARTED);
            requireBus(transaction, trip.busId(), clock.dateOf(trip.arrivalAt()));
            if (maintenanceRepository.isInWorkshop(transaction, trip.busId())) {
                throw ApplicationException.ruleBroken("the bus is still in the workshop");
            }
            if (tripRepository.isBusOrCrewOnTheRoad(transaction, id, trip.busId())) {
                throw ApplicationException.ruleBroken("the bus or someone of the crew hasn't arrived from another trip");
            }
            tripRepository.updateStatus(transaction, id, Trip.Status.DEPARTED, updatedBy, clock.now());
            return null;
        });
        return findTrip(id);
    }

    /** TRP-07: the bus is free after its turnaround and the crew at once; the event does the rest. */
    public Trip.Detail arrive(UUID id, UUID updatedBy) {
        database.inTransaction(transaction -> {
            Instant now = clock.now();
            lockForChange(transaction, id, Trip.Status.ARRIVED);
            tripRepository.updateStatus(transaction, id, Trip.Status.ARRIVED, updatedBy, now);
            int turnaroundMinutes = settingRepository.find(transaction).busTurnaroundMinutes();
            calendarRepository.endBus(transaction, id, now.plus(Duration.ofMinutes(turnaroundMinutes)));
            calendarRepository.endEmployees(transaction, id, now);
            eventService.publish(transaction, EventName.TRIP_ARRIVED, id);
            return null;
        });
        return findTrip(id);
    }

    /** TRP-09: every paid booking gets all its money back. */
    public Trip.Detail cancel(UUID id, String reason, UUID cancelledBy) {
        database.inTransaction(transaction -> {
            Trip trip = lockForChange(transaction, id, Trip.Status.CANCELLED);
            tripRepository.cancel(transaction, id, reason, cancelledBy, clock.now());
            calendarRepository.releaseBus(transaction, id);
            calendarRepository.releaseEmployees(transaction, id);
            bookingService.cancelBookingsOfTrip(transaction, id, "perjalanan dibatalkan, " + reason, cancelledBy);
            for (Trip.CrewMember member : tripRepository.findCrew(transaction, id)) {
                notificationService.notifyEmployee(
                        transaction,
                        member.employeeId(),
                        Notification.Kind.TRIP_CANCELLED,
                        "Batal: " + trip.routeName(),
                        describe(trip) + " dibatalkan: " + reason + ".",
                        id,
                        "cancelled");
            }
            return null;
        });
        return findTrip(id);
    }

    private Trip lock(SqlSession transaction, UUID id) {
        return tripRepository.lockTrip(transaction, id).orElseThrow(() -> ApplicationException.notFound("trip"));
    }

    /** TRP-05 */
    private Trip lockForChange(SqlSession transaction, UUID id, Trip.Status next) {
        Trip trip = lock(transaction, id);
        if (!trip.status().canBecome(next)) {
            throw ApplicationException.ruleBroken(
                    "a trip that is " + trip.status().value() + " can't become " + next.value());
        }
        return trip;
    }
}
