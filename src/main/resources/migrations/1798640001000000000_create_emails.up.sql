ALTER TABLE bookings ADD COLUMN contact_email text;

-- every email we sent or still have to send, with its text as the customer got it
CREATE TABLE emails (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , booking_id uuid NOT NULL REFERENCES bookings (id)
    , kind text NOT NULL
    , recipient text NOT NULL
    , subject text NOT NULL
    , text_body text NOT NULL
    , html_body text NOT NULL
    , status text NOT NULL
    , error text
    , created_at bigint NOT NULL
    , sent_at bigint
    , CONSTRAINT emails_kind_check CHECK (kind IN ('payment_link', 'ticket', 'cancellation'))
    , CONSTRAINT emails_status_check CHECK (status IN ('queued', 'sent', 'failed'))
);

CREATE INDEX emails_booking_id_idx ON emails (booking_id, id);
