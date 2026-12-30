-- a bus's calendar: trips and work orders both take their time here, so PostgreSQL itself refuses a bus that is
-- on two trips at once, or on a trip while in the workshop
CREATE TABLE bus_schedules (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , bus_id uuid NOT NULL REFERENCES buses (id)
    , purpose text NOT NULL
    -- the trip or the work order
    , record_id uuid NOT NULL
    -- nanoseconds since 1970, the end not included
    , during int8range NOT NULL
    , CONSTRAINT bus_schedules_purpose_check CHECK (purpose IN ('trip', 'work_order'))
    , CONSTRAINT bus_schedules_record_key UNIQUE (record_id)
    , CONSTRAINT bus_schedules_during_check CHECK (NOT isempty(during))
    , CONSTRAINT bus_schedules_overlap EXCLUDE USING gist (bus_id WITH =, during WITH &&)
);
