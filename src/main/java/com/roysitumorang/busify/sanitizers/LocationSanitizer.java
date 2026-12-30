package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.models.City;
import com.roysitumorang.busify.models.Province;
import com.roysitumorang.busify.models.Terminal;
import com.roysitumorang.busify.router.RequestBody;

/** Reads the bodies of the province, city and terminal routes. */
public final class LocationSanitizer {
    private LocationSanitizer() {
    }

    public static Province.Input province(RequestBody body) {
        Province.Input input = new Province.Input(body.text("name", 100));
        body.finish();
        return input;
    }

    public static City.Input city(RequestBody body) {
        City.Input input = new City.Input(body.uuid("province_id"), body.text("name", 100));
        body.finish();
        return input;
    }

    public static Terminal.Input terminal(RequestBody body) {
        Terminal.Input input = new Terminal.Input(
                body.uuid("city_id"), body.text("name", 100), body.optionalText("address", 500));
        body.finish();
        return input;
    }
}
