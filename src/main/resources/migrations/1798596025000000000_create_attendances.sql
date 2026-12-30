-- the roster and the attendance in one row: planned by HR, then filled in by clocking in and out
CREATE TABLE attendances (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , employee_id uuid NOT NULL REFERENCES employees (id)
    , shift_id uuid NOT NULL REFERENCES shifts (id)
    , work_date date NOT NULL
    , clock_in_at bigint
    , clock_out_at bigint
    , late_minutes integer NOT NULL DEFAULT 0
    , worked_minutes integer NOT NULL DEFAULT 0
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    , CONSTRAINT attendances_work_date_key UNIQUE (employee_id, work_date)
    , CONSTRAINT attendances_clock_check CHECK (clock_out_at >= clock_in_at)
);

CREATE INDEX attendances_work_date_idx ON attendances (work_date);
