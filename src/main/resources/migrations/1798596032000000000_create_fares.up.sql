CREATE TABLE fares (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , route_id uuid NOT NULL REFERENCES routes (id)
    , bus_type_id uuid NOT NULL REFERENCES bus_types (id)
    , from_stop integer NOT NULL
    , to_stop integer NOT NULL
    , price bigint NOT NULL
    -- the departure dates it applies to
    , valid_during daterange NOT NULL
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    , CONSTRAINT fares_stops_check CHECK (from_stop < to_stop)
    , CONSTRAINT fares_price_check CHECK (price > 0)
    -- one price at a time for the same journey
    , CONSTRAINT fares_overlap UNIQUE (route_id, bus_type_id, from_stop, to_stop, valid_during WITHOUT OVERLAPS)
);
