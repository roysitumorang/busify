CREATE TABLE tickets (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , booking_id uuid NOT NULL REFERENCES bookings (id)
    , trip_id uuid NOT NULL REFERENCES trips (id)
    , seat_number text NOT NULL
    -- the part of the route the seat is taken for: [from_stop, to_stop)
    , segment int4range NOT NULL
    , passenger_name text COLLATE case_insensitive NOT NULL
    , passenger_id_number text
    , price bigint NOT NULL
    , status text NOT NULL
    , boarded_at bigint
    , CONSTRAINT tickets_status_check CHECK (status IN ('held', 'paid', 'boarded', 'cancelled', 'expired'))
    , CONSTRAINT tickets_segment_check CHECK (NOT isempty(segment))
    -- a seat is sold once per part of the route: 1A from stop 1 to 2 and 1A from 2 to 3 go together, 1 to 3 doesn't
    , CONSTRAINT tickets_seat_overlap EXCLUDE USING gist (trip_id WITH =, seat_number WITH =, segment WITH &&)
        WHERE (status IN ('held', 'paid', 'boarded'))
);

CREATE INDEX tickets_booking_id_idx ON tickets (booking_id);
