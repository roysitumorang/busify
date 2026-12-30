-- report: how full each arrived trip was, written once by the event trip.arrived
CREATE TABLE trip_results (
    trip_id uuid NOT NULL PRIMARY KEY REFERENCES trips (id)
    , route_id uuid NOT NULL REFERENCES routes (id)
    , bus_id uuid NOT NULL REFERENCES buses (id)
    , departure_date date NOT NULL
    , capacity integer NOT NULL
    , tickets_sold integer NOT NULL
    , passengers_boarded integer NOT NULL
    -- seats × km sold and offered: a seat sold for half the route counts half
    , seat_km_sold bigint NOT NULL
    , seat_km_offered bigint NOT NULL
    , distance_km integer NOT NULL
    , sales_amount bigint NOT NULL
);

CREATE INDEX trip_results_departure_date_idx ON trip_results (departure_date);
