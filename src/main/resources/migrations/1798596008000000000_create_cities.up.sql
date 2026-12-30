CREATE TABLE cities (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , province_id uuid NOT NULL REFERENCES provinces (id)
    , name text COLLATE case_insensitive NOT NULL
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    -- soft deletion: a deleted row leaves every list, but what refers to it stays readable
    , deleted_by uuid REFERENCES users (id)
    , deleted_at bigint
);

CREATE UNIQUE INDEX cities_name_key ON cities (province_id, name) WHERE deleted_at IS NULL;
