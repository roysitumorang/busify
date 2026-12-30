CREATE TABLE driving_licences (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , employee_id uuid NOT NULL REFERENCES employees (id)
    , licence_class text NOT NULL
    , licence_number text NOT NULL
    , expires_on date NOT NULL
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    -- soft deletion: a deleted row leaves every list, but what refers to it stays readable
    , deleted_by uuid REFERENCES users (id)
    , deleted_at bigint
    , CONSTRAINT driving_licences_licence_class_check CHECK (licence_class IN ('a', 'a_umum', 'b1', 'b1_umum', 'b2', 'b2_umum'))
);

CREATE INDEX driving_licences_employee_id_idx ON driving_licences (employee_id, expires_on) WHERE deleted_at IS NULL;
CREATE INDEX driving_licences_expires_on_idx ON driving_licences (expires_on) WHERE deleted_at IS NULL;
