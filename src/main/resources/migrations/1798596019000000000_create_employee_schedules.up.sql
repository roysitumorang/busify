-- an employee's calendar: crew duties and approved leaves both take their time here, so PostgreSQL itself refuses a
-- driver who is on two trips at once, or on a trip during a leave
CREATE TABLE employee_schedules (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , employee_id uuid NOT NULL REFERENCES employees (id)
    , purpose text NOT NULL
    -- the trip or the leave
    , record_id uuid NOT NULL
    , during int8range NOT NULL
    , CONSTRAINT employee_schedules_purpose_check CHECK (purpose IN ('trip', 'leave'))
    , CONSTRAINT employee_schedules_record_key UNIQUE (record_id, employee_id)
    , CONSTRAINT employee_schedules_during_check CHECK (NOT isempty(during))
    , CONSTRAINT employee_schedules_overlap EXCLUDE USING gist (employee_id WITH =, during WITH &&)
);
