package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.models.Bus;
import com.roysitumorang.busify.models.BusDocument;
import com.roysitumorang.busify.models.Money;
import com.roysitumorang.busify.router.RequestBody;

/** Reads the bodies of the bus, bus document and odometer routes. */
public final class BusSanitizer {
    static final int MAXIMUM_KM = 10_000_000;

    private BusSanitizer() {
    }

    public static Bus.Input newBus(RequestBody body) {
        return read(body, Bus.Status.ACTIVE, body.integer("odometer_km", 0, MAXIMUM_KM));
    }

    public static Bus.Input existingBus(RequestBody body) {
        return read(body, body.choice("status", Bus.Status.class), 0);
    }

    private static Bus.Input read(RequestBody body, Bus.Status status, int odometerKm) {
        Bus.Input input = new Bus.Input(
                body.uuid("bus_type_id"),
                body.text("registration_number", 15),
                body.text("fleet_number", 20),
                body.text("brand", 50),
                body.text("chassis_number", 50),
                body.text("engine_number", 50),
                body.integer("manufacture_year", 1950, 2100),
                body.optionalDate("purchased_on"),
                body.optionalNumber("purchase_price", 0, Money.MAXIMUM),
                status,
                odometerKm);
        body.finish();
        return input;
    }

    public static BusDocument.Input document(RequestBody body) {
        BusDocument.Input input = new BusDocument.Input(
                body.choice("document_type", BusDocument.Type.class),
                body.text("document_number", 50),
                body.date("issued_on"),
                body.date("expires_on"));
        body.require(
                input.issuedOn() == null || input.expiresOn() == null || !input.expiresOn().isBefore(input.issuedOn()),
                "expires_on",
                "must not be before issued_on");
        body.finish();
        return input;
    }

    public static int reading(RequestBody body) {
        int readingKm = body.integer("reading_km", 0, MAXIMUM_KM);
        body.finish();
        return readingKm;
    }
}
