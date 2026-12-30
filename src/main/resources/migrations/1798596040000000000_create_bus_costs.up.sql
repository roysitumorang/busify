-- report: what each bus cost to maintain per month, kept up to date by the event work_order.completed
CREATE TABLE bus_costs (
    bus_id uuid NOT NULL REFERENCES buses (id)
    -- the first day of the month
    , month date NOT NULL
    , work_order_count integer NOT NULL DEFAULT 0
    , parts_cost bigint NOT NULL DEFAULT 0
    , labor_cost bigint NOT NULL DEFAULT 0
    , PRIMARY KEY (bus_id, month)
);
