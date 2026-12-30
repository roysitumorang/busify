CREATE TABLE bookings (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    -- what the customer quotes, such as "K7M2QX"
    , code text NOT NULL
    , trip_id uuid NOT NULL REFERENCES trips (id)
    , from_stop integer NOT NULL
    , to_stop integer NOT NULL
    , contact_name text COLLATE case_insensitive NOT NULL
    , contact_phone text NOT NULL
    , status text NOT NULL
    , total_amount bigint NOT NULL
    , refund_amount bigint NOT NULL DEFAULT 0
    -- an unpaid booking gives its seats back at this time
    , hold_expires_at bigint NOT NULL
    , paid_at bigint
    , cancelled_at bigint
    , cancellation_reason text
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    , CONSTRAINT bookings_code_key UNIQUE (code)
    , CONSTRAINT bookings_status_check CHECK (status IN ('held', 'paid', 'cancelled', 'expired'))
    , CONSTRAINT bookings_stops_check CHECK (from_stop < to_stop)
    , CONSTRAINT bookings_refund_amount_check CHECK (refund_amount BETWEEN 0 AND total_amount)
);

CREATE INDEX bookings_trip_id_idx ON bookings (trip_id, id);
CREATE INDEX bookings_hold_expires_at_idx ON bookings (hold_expires_at) WHERE status = 'held';
