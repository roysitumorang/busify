CREATE TABLE work_orders (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , number bigint GENERATED ALWAYS AS IDENTITY
    , bus_id uuid NOT NULL REFERENCES buses (id)
    -- the regular service it carries out; null for a repair
    , service_schedule_id uuid REFERENCES service_schedules (id)
    , mechanic_id uuid REFERENCES employees (id)
    , work_type text NOT NULL
    , description text NOT NULL
    , status text NOT NULL
    , planned_start_at bigint NOT NULL
    , planned_end_at bigint NOT NULL
    , started_at bigint
    , completed_at bigint
    , odometer_km integer
    , parts_cost bigint NOT NULL DEFAULT 0
    , labor_cost bigint NOT NULL DEFAULT 0
    , total_cost bigint GENERATED ALWAYS AS (parts_cost + labor_cost) STORED
    , notes text
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    , CONSTRAINT work_orders_number_key UNIQUE (number)
    , CONSTRAINT work_orders_work_type_check CHECK (work_type IN ('service', 'repair'))
    , CONSTRAINT work_orders_status_check CHECK (status IN ('planned', 'in_progress', 'completed', 'cancelled'))
    , CONSTRAINT work_orders_planned_check CHECK (planned_end_at > planned_start_at)
);

CREATE INDEX work_orders_bus_id_idx ON work_orders (bus_id, id);
CREATE INDEX work_orders_status_idx ON work_orders (status, id);
