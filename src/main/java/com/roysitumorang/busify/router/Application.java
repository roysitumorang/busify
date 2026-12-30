package com.roysitumorang.busify.router;

import com.roysitumorang.busify.config.ApplicationConfig;
import com.roysitumorang.busify.controllers.AttendanceController;
import com.roysitumorang.busify.controllers.BookingController;
import com.roysitumorang.busify.controllers.BusController;
import com.roysitumorang.busify.controllers.BusTypeController;
import com.roysitumorang.busify.controllers.Controller;
import com.roysitumorang.busify.controllers.EmployeeController;
import com.roysitumorang.busify.controllers.FeatureController;
import com.roysitumorang.busify.controllers.HealthController;
import com.roysitumorang.busify.controllers.LocationController;
import com.roysitumorang.busify.controllers.MaintenanceController;
import com.roysitumorang.busify.controllers.NotificationController;
import com.roysitumorang.busify.controllers.PaymentRequestController;
import com.roysitumorang.busify.controllers.PayrollController;
import com.roysitumorang.busify.controllers.PushTargetController;
import com.roysitumorang.busify.controllers.ReportController;
import com.roysitumorang.busify.controllers.RouteController;
import com.roysitumorang.busify.controllers.SettingController;
import com.roysitumorang.busify.controllers.SparePartController;
import com.roysitumorang.busify.controllers.TripController;
import com.roysitumorang.busify.controllers.UserController;
import com.roysitumorang.busify.cron.Scheduler;
import com.roysitumorang.busify.externals.FirebaseClient;
import com.roysitumorang.busify.externals.KafkaTopics;
import com.roysitumorang.busify.externals.KaseraClient;
import com.roysitumorang.busify.externals.KirimEmailClient;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.helper.Log;
import com.roysitumorang.busify.models.EventName;
import com.roysitumorang.busify.repositories.AttendanceRepository;
import com.roysitumorang.busify.repositories.BookingRepository;
import com.roysitumorang.busify.repositories.BusRepository;
import com.roysitumorang.busify.repositories.BusTypeRepository;
import com.roysitumorang.busify.repositories.CalendarRepository;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.EmailRepository;
import com.roysitumorang.busify.repositories.EmployeeRepository;
import com.roysitumorang.busify.repositories.EventRepository;
import com.roysitumorang.busify.repositories.LocationRepository;
import com.roysitumorang.busify.repositories.MaintenanceRepository;
import com.roysitumorang.busify.repositories.Migrator;
import com.roysitumorang.busify.repositories.NotificationRepository;
import com.roysitumorang.busify.repositories.PaymentRequestRepository;
import com.roysitumorang.busify.repositories.PayrollRepository;
import com.roysitumorang.busify.repositories.PushTargetRepository;
import com.roysitumorang.busify.repositories.ReportRepository;
import com.roysitumorang.busify.repositories.RouteRepository;
import com.roysitumorang.busify.repositories.SettingRepository;
import com.roysitumorang.busify.repositories.SparePartRepository;
import com.roysitumorang.busify.repositories.TripRepository;
import com.roysitumorang.busify.repositories.UserRepository;
import com.roysitumorang.busify.services.AttendanceService;
import com.roysitumorang.busify.services.BookingService;
import com.roysitumorang.busify.services.BusService;
import com.roysitumorang.busify.services.BusTypeService;
import com.roysitumorang.busify.services.EmailService;
import com.roysitumorang.busify.services.EmployeeService;
import com.roysitumorang.busify.services.EventConsumer;
import com.roysitumorang.busify.services.EventRelay;
import com.roysitumorang.busify.services.EventService;
import com.roysitumorang.busify.services.LocationService;
import com.roysitumorang.busify.services.MaintenanceService;
import com.roysitumorang.busify.services.NotificationService;
import com.roysitumorang.busify.services.PaymentRequestService;
import com.roysitumorang.busify.services.PayrollService;
import com.roysitumorang.busify.services.PushService;
import com.roysitumorang.busify.services.ReportService;
import com.roysitumorang.busify.services.RouteService;
import com.roysitumorang.busify.services.SettingService;
import com.roysitumorang.busify.services.SparePartService;
import com.roysitumorang.busify.services.TokenService;
import com.roysitumorang.busify.services.TripService;
import com.roysitumorang.busify.services.UserService;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalTime;
import java.util.List;

/**
 * Puts the application together: every repository, service and controller is made here, by hand, so this file shows
 * who needs whom. Then it starts and stops the parts in order.
 */
public final class Application implements AutoCloseable {
    private final ApplicationConfig config;
    private final Database database;
    private final EventRelay eventRelay;
    private final EventConsumer eventConsumer;
    private final Scheduler scheduler;
    private final Router router = new Router();
    private final ApiServer apiServer;
    private final Services services;

    /** The services, for the command line and the tests. */
    public record Services(
            UserService users,
            EventService events,
            BusService buses,
            EmployeeService employees,
            MaintenanceService maintenance,
            BookingService bookings) {
    }

    public Application(ApplicationConfig config, Clock systemClock) throws IOException {
        this.config = config;
        CompanyClock clock = new CompanyClock(systemClock, config.timeZone());
        database = new Database(config.databaseUrl(), config.databaseMaxConnections());

        // repositories
        UserRepository userRepository = new UserRepository();
        EventRepository eventRepository = new EventRepository();
        SettingRepository settingRepository = new SettingRepository();
        NotificationRepository notificationRepository = new NotificationRepository();
        CalendarRepository calendarRepository = new CalendarRepository();
        BusTypeRepository busTypeRepository = new BusTypeRepository();
        BusRepository busRepository = new BusRepository();
        EmployeeRepository employeeRepository = new EmployeeRepository();
        MaintenanceRepository maintenanceRepository = new MaintenanceRepository();
        RouteRepository routeRepository = new RouteRepository();
        TripRepository tripRepository = new TripRepository();
        BookingRepository bookingRepository = new BookingRepository();
        PaymentRequestRepository paymentRequestRepository = new PaymentRequestRepository();

        // outside services
        KaseraClient kaseraClient = new KaseraClient(config.kasera());
        KirimEmailClient kirimEmailClient = new KirimEmailClient(config.kirimEmail());
        FirebaseClient firebaseClient = new FirebaseClient(config.firebase());

        // services
        TokenService tokenService = new TokenService(config.jwtIssuer(), config.rsaPrivateKey(), config.rsaPublicKey());
        UserService userService = new UserService(database, userRepository, tokenService, clock, config);
        EventService eventService = new EventService(database, eventRepository, clock);
        SettingService settingService = new SettingService(database, settingRepository, clock);
        NotificationService notificationService = new NotificationService(
                database, notificationRepository, userRepository, eventService, clock);
        LocationService locationService = new LocationService(database, new LocationRepository(), clock);
        BusTypeService busTypeService = new BusTypeService(database, busTypeRepository, clock);
        BusService busService = new BusService(
                database, busRepository, calendarRepository, busTypeService, settingRepository, notificationService, clock);
        SparePartService sparePartService =
                new SparePartService(database, new SparePartRepository(), eventService, notificationService, clock);
        MaintenanceService maintenanceService = new MaintenanceService(
                database, maintenanceRepository, calendarRepository, employeeRepository, settingRepository, busService,
                sparePartService, eventService, notificationService, clock);
        EmployeeService employeeService = new EmployeeService(
                database, employeeRepository, calendarRepository, settingRepository, notificationService, clock);
        AttendanceService attendanceService = new AttendanceService(
                database, new AttendanceRepository(), calendarRepository, settingRepository, employeeService,
                notificationService, clock);
        PayrollService payrollService =
                new PayrollService(database, new PayrollRepository(), employeeRepository, clock);
        RouteService routeService =
                new RouteService(database, routeRepository, locationService, busTypeService, clock);
        EmailService emailService = new EmailService(
                database, new EmailRepository(), bookingRepository, tripRepository, routeRepository, settingRepository,
                kirimEmailClient, eventService, clock);
        PushService pushService = new PushService(
                database, new PushTargetRepository(), notificationRepository, firebaseClient, clock);
        BookingService bookingService = new BookingService(
                database, bookingRepository, tripRepository, routeRepository, busTypeRepository, settingRepository,
                paymentRequestRepository, emailService, eventService, clock);
        PaymentRequestService paymentRequestService = new PaymentRequestService(
                database, paymentRequestRepository, bookingRepository, bookingService, tripRepository, kaseraClient,
                emailService, notificationService, clock);
        TripService tripService = new TripService(
                database, tripRepository, routeRepository, busRepository, employeeRepository, maintenanceRepository,
                calendarRepository, settingRepository, bookingService, notificationService,
                eventService, clock);
        ReportService reportService = new ReportService(
                database, new ReportRepository(), bookingRepository, tripRepository, routeRepository,
                maintenanceRepository, clock);
        services = new Services(
                userService, eventService, busService, employeeService, maintenanceService, bookingService);

        // who listens to which event
        eventService
                .on(EventName.BOOKING_PAID, reportService::addSale)
                .on(EventName.BOOKING_CANCELLED, reportService::addRefund)
                .on(EventName.TRIP_ARRIVED, (transaction, event) -> {
                    ReportService.TripDistance trip = reportService.addTripResult(transaction, event);
                    busService.addTripDistance(transaction, trip.busId(), trip.distanceKm());
                })
                .on(EventName.WORK_ORDER_COMPLETED, reportService::addBusCost)
                .on(EventName.SPARE_PART_LOW, sparePartService::notifyLowStock)
                .onOutside(EventName.EMAIL_REQUESTED, emailService::send)
                .onOutside(EventName.NOTIFICATION_CREATED, pushService::push);

        // routes
        List<Controller> controllers = List.of(
                new HealthController(database),
                new UserController(userService),
                new SettingController(settingService),
                new NotificationController(notificationService),
                new LocationController(locationService),
                new BusTypeController(busTypeService),
                new BusController(busService),
                new MaintenanceController(maintenanceService),
                new SparePartController(sparePartService),
                new EmployeeController(employeeService),
                new AttendanceController(attendanceService),
                new PayrollController(payrollService),
                new RouteController(routeService),
                new TripController(tripService, bookingService),
                new BookingController(bookingService, emailService),
                new PaymentRequestController(paymentRequestService),
                new PushTargetController(pushService),
                new FeatureController(new FeatureController.Features(
                        kaseraClient.isOn(), kirimEmailClient.isOn(), firebaseClient.isOn())),
                new ReportController(reportService));
        controllers.forEach(controller -> controller.mount(router));

        // background work
        eventRelay = new EventRelay(database, eventRepository, clock, config.kafkaBrokers(), config.kafkaPrefix());
        eventConsumer = new EventConsumer(eventService, config.kafkaBrokers(), config.kafkaPrefix());
        scheduler = new Scheduler(database, clock);
        apiServer = new ApiServer(config.port(), router, userService::authenticate, config.corsOrigins());
    }

    public Services services() {
        return services;
    }

    public Router router() {
        return router;
    }

    public int port() {
        return apiServer.port();
    }

    /** Updates the schema, then starts the event threads, the scheduled tasks and the HTTP server. */
    public void start() {
        new Migrator(database).migrate();
        KafkaTopics.prepare(config.kafkaBrokers(), config.kafkaReplicationFactor(), config.kafkaPrefix());
        eventRelay.start();
        eventConsumer.start();
        scheduler
                .every(Duration.ofMinutes(1), "expire seat holds", services.bookings()::expireHolds)
                .daily(LocalTime.of(6, 0), "remind", this::remind)
                .daily(LocalTime.of(2, 30), "clean up", () -> {
                    services.users().deleteExpiredTokens();
                    services.events().deleteOldProcessedEvents();
                });
        apiServer.start();
    }

    /** NTF-01: the daily warnings. Each looks at its own records, so one that fails doesn't stop the others. */
    public void remind() {
        List<Runnable> reminders = List.of(
                services.buses()::remindExpiringDocuments,
                services.employees()::remindExpiringLicences,
                services.maintenance()::remindDueServices);
        for (Runnable reminder : reminders) {
            try {
                reminder.run();
            } catch (RuntimeException exception) {
                Log.error("Application-remind", "ErrRemind", exception);
            }
        }
    }

    /** Stops in the opposite order, so that running requests can still finish their work. */
    @Override
    public void close() throws Exception {
        apiServer.stop(config.shutdownTimeout());
        scheduler.close();
        eventConsumer.close();
        eventRelay.close();
        database.close();
    }
}
