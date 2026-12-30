CREATE TABLE buses (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , bus_type_id uuid NOT NULL REFERENCES bus_types (id)
    , registration_number text COLLATE case_insensitive NOT NULL
    , fleet_number text COLLATE case_insensitive NOT NULL
    , brand text NOT NULL
    , chassis_number text COLLATE case_insensitive NOT NULL
    , engine_number text COLLATE case_insensitive NOT NULL
    , manufacture_year integer NOT NULL
    , purchased_on date
    , purchase_price bigint
    , status text NOT NULL
    , odometer_km integer NOT NULL
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    -- soft deletion: a deleted row leaves every list, but what refers to it stays readable
    , deleted_by uuid REFERENCES users (id)
    , deleted_at bigint
    , CONSTRAINT buses_status_check CHECK (status IN ('active', 'retired'))
    , CONSTRAINT buses_odometer_km_check CHECK (odometer_km >= 0)
);

CREATE UNIQUE INDEX buses_registration_number_key ON buses (registration_number) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX buses_fleet_number_key ON buses (fleet_number) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX buses_chassis_number_key ON buses (chassis_number) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX buses_engine_number_key ON buses (engine_number) WHERE deleted_at IS NULL;
