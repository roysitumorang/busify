CREATE TABLE shifts (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , name text COLLATE case_insensitive NOT NULL
    , starts_at time NOT NULL
    -- earlier than starts_at when the shift ends the next day
    , ends_at time NOT NULL
    , late_tolerance_minutes integer NOT NULL
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    -- soft deletion: a deleted row leaves every list, but what refers to it stays readable
    , deleted_by uuid REFERENCES users (id)
    , deleted_at bigint
    , CONSTRAINT shifts_times_check CHECK (starts_at <> ends_at)
);

CREATE UNIQUE INDEX shifts_name_key ON shifts (name) WHERE deleted_at IS NULL;
