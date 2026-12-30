CREATE TABLE bus_types (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , name text COLLATE case_insensitive NOT NULL
    -- the seat plan: rows of left + right seats, a full back row, minus the seats taken out
    , row_count integer NOT NULL
    , left_seats integer NOT NULL
    , right_seats integer NOT NULL
    , back_row_seats integer NOT NULL
    , removed_seats text[] NOT NULL DEFAULT '{}'
    -- the seats left to sell, counted by the backend from the seat plan
    , capacity integer NOT NULL
    , facilities text[] NOT NULL DEFAULT '{}'
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    -- soft deletion: a deleted row leaves every list, but what refers to it stays readable
    , deleted_by uuid REFERENCES users (id)
    , deleted_at bigint
    , CONSTRAINT bus_types_capacity_check CHECK (capacity > 0)
);

CREATE UNIQUE INDEX bus_types_name_key ON bus_types (name) WHERE deleted_at IS NULL;
