-- regular services of a bus, such as "engine oil" every 10,000 km or 180 days, whichever comes first
CREATE TABLE service_schedules (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , bus_id uuid NOT NULL REFERENCES buses (id)
    , name text COLLATE case_insensitive NOT NULL
    , interval_km integer
    , interval_days integer
    , last_service_km integer NOT NULL
    , last_service_on date NOT NULL
    -- computed by PostgreSQL, so they never disagree with the columns above
    , next_service_km integer GENERATED ALWAYS AS (last_service_km + interval_km) STORED
    , next_service_on date GENERATED ALWAYS AS (last_service_on + interval_days) STORED
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    -- soft deletion: a deleted row leaves every list, but what refers to it stays readable
    , deleted_by uuid REFERENCES users (id)
    , deleted_at bigint
    , CONSTRAINT service_schedules_interval_check CHECK (interval_km > 0 OR interval_days > 0)
);

CREATE UNIQUE INDEX service_schedules_name_key ON service_schedules (bus_id, name) WHERE deleted_at IS NULL;
