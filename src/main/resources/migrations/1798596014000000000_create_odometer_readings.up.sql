CREATE TABLE odometer_readings (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , bus_id uuid NOT NULL REFERENCES buses (id)
    , reading_km integer NOT NULL
    -- manual, trip (distance added on arrival) or work_order
    , source text NOT NULL
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , CONSTRAINT odometer_readings_source_check CHECK (source IN ('manual', 'trip', 'work_order'))
);

CREATE INDEX odometer_readings_bus_id_idx ON odometer_readings (bus_id, id);
