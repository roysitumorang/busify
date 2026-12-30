-- one row: the company and its rules
CREATE TABLE settings (
    id integer NOT NULL PRIMARY KEY DEFAULT 1
    , company_name text NOT NULL
    , address text
    , phone text
    , seat_hold_minutes integer NOT NULL
    , free_cancellation_hours integer NOT NULL
    , no_refund_hours integer NOT NULL
    , cancellation_fee_percent integer NOT NULL
    , bus_turnaround_minutes integer NOT NULL
    , reminder_days integer NOT NULL
    , reminder_km integer NOT NULL
    , annual_leave_days integer NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    , CONSTRAINT settings_id_check CHECK (id = 1)
    , CONSTRAINT settings_cancellation_hours_check CHECK (no_refund_hours <= free_cancellation_hours)
);

INSERT INTO settings (
    company_name, seat_hold_minutes, free_cancellation_hours, no_refund_hours, cancellation_fee_percent
    , bus_turnaround_minutes, reminder_days, reminder_km, annual_leave_days, updated_at
) VALUES ('Busify', 30, 24, 2, 25, 60, 30, 1000, 12, 0);
