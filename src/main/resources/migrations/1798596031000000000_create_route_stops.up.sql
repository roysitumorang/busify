CREATE TABLE route_stops (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , route_id uuid NOT NULL REFERENCES routes (id)
    -- 1 for the first stop, then 2, 3, ...
    , stop_order integer NOT NULL
    , terminal_id uuid NOT NULL REFERENCES terminals (id)
    -- both counted from the first stop
    , distance_km integer NOT NULL
    , minutes_from_start integer NOT NULL
    , CONSTRAINT route_stops_stop_order_key UNIQUE (route_id, stop_order)
    , CONSTRAINT route_stops_terminal_key UNIQUE (route_id, terminal_id)
);

CREATE INDEX route_stops_terminal_id_idx ON route_stops (terminal_id);
