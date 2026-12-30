CREATE TABLE trips (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , route_id uuid NOT NULL REFERENCES routes (id)
    , bus_id uuid NOT NULL REFERENCES buses (id)
    -- copied from the bus when the trip is made: the seats and fares of the trip
    , bus_type_id uuid NOT NULL REFERENCES bus_types (id)
    , departure_at bigint NOT NULL
    , arrival_at bigint NOT NULL
    , departure_date date NOT NULL
    , status text NOT NULL
    , departed_at bigint
    , arrived_at bigint
    , cancellation_reason text
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    , CONSTRAINT trips_status_check CHECK (status IN ('scheduled', 'boarding', 'departed', 'arrived', 'cancelled'))
    , CONSTRAINT trips_times_check CHECK (arrival_at > departure_at)
);

CREATE INDEX trips_departure_at_idx ON trips (departure_at, id);
CREATE INDEX trips_route_id_idx ON trips (route_id, departure_date);
