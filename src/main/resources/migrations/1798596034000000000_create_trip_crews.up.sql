CREATE TABLE trip_crews (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , trip_id uuid NOT NULL REFERENCES trips (id)
    , employee_id uuid NOT NULL REFERENCES employees (id)
    , duty text NOT NULL
    , CONSTRAINT trip_crews_employee_key UNIQUE (trip_id, employee_id)
    , CONSTRAINT trip_crews_duty_check CHECK (duty IN ('driver', 'conductor'))
);

CREATE INDEX trip_crews_employee_id_idx ON trip_crews (employee_id);
