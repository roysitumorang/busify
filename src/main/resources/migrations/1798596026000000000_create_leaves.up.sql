CREATE TABLE leaves (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , employee_id uuid NOT NULL REFERENCES employees (id)
    , leave_type text NOT NULL
    , starts_on date NOT NULL
    , ends_on date NOT NULL
    , day_count integer GENERATED ALWAYS AS (ends_on - starts_on + 1) STORED
    , reason text NOT NULL
    , status text NOT NULL
    , decided_by uuid REFERENCES users (id)
    , decided_at bigint
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    , CONSTRAINT leaves_leave_type_check CHECK (leave_type IN ('annual', 'sick', 'unpaid'))
    , CONSTRAINT leaves_status_check CHECK (status IN ('pending', 'approved', 'rejected', 'cancelled'))
    , CONSTRAINT leaves_dates_check CHECK (ends_on >= starts_on)
);

CREATE INDEX leaves_employee_id_idx ON leaves (employee_id, starts_on);
