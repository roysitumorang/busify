-- where buses stop: a terminal, a pool or an agent's office
CREATE TABLE terminals (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , city_id uuid NOT NULL REFERENCES cities (id)
    , name text COLLATE case_insensitive NOT NULL
    , address text
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    -- soft deletion: a deleted row leaves every list, but what refers to it stays readable
    , deleted_by uuid REFERENCES users (id)
    , deleted_at bigint
);

CREATE UNIQUE INDEX terminals_name_key ON terminals (city_id, name) WHERE deleted_at IS NULL;
