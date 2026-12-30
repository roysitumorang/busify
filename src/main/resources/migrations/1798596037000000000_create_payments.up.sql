-- money in (payment) and out (refund) of a booking
CREATE TABLE payments (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , booking_id uuid NOT NULL REFERENCES bookings (id)
    , kind text NOT NULL
    , method text NOT NULL
    , amount bigint NOT NULL
    -- the bank's transfer number, for instance
    , reference text
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , CONSTRAINT payments_kind_check CHECK (kind IN ('payment', 'refund'))
    , CONSTRAINT payments_method_check CHECK (method IN ('cash', 'bank_transfer'))
    , CONSTRAINT payments_amount_check CHECK (amount > 0)
    -- a booking is paid once and refunded at most once
    , CONSTRAINT payments_kind_key UNIQUE (booking_id, kind)
);

CREATE INDEX payments_created_at_idx ON payments (created_at);
