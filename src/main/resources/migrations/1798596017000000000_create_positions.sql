CREATE TABLE positions (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , name text COLLATE case_insensitive NOT NULL
    -- what people in this position may be assigned to: only a driver drives, only a mechanic repairs
    , job_type text NOT NULL
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    -- soft deletion: a deleted row leaves every list, but what refers to it stays readable
    , deleted_by uuid REFERENCES users (id)
    , deleted_at bigint
    , CONSTRAINT positions_job_type_check CHECK (job_type IN ('driver', 'conductor', 'mechanic', 'office'))
);

CREATE UNIQUE INDEX positions_name_key ON positions (name) WHERE deleted_at IS NULL;
