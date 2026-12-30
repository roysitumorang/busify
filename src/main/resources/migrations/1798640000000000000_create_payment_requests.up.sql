-- online payments asked from the payment gateway; a booking can have several, but only one is ever booked as its payment
CREATE TABLE payment_requests (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , booking_id uuid NOT NULL REFERENCES bookings (id)
    , gateway text NOT NULL
    -- the gateway's code, such as qris; null when the customer chooses on the gateway's page
    , payment_method text
    , amount bigint NOT NULL
    , status text NOT NULL
    -- the gateway's own id of the payment, known once it answered
    , gateway_reference text
    -- what the customer pays with: a QRIS text (qr), a virtual account number (payment_code) or a page (redirect)
    , payment_type text
    , payment_code text
    , bank text
    , checkout_url text
    , expires_at bigint NOT NULL
    , paid_at bigint
    -- why it failed, or why the money has to go back
    , note text
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    , CONSTRAINT payment_requests_gateway_check CHECK (gateway IN ('kasera'))
    , CONSTRAINT payment_requests_status_check
        CHECK (status IN ('pending', 'paid', 'failed', 'expired', 'refund_needed', 'refunded'))
    , CONSTRAINT payment_requests_payment_type_check CHECK (payment_type IN ('qr', 'payment_code', 'redirect'))
    , CONSTRAINT payment_requests_amount_check CHECK (amount > 0)
);

CREATE INDEX payment_requests_booking_id_idx ON payment_requests (booking_id, id);
CREATE INDEX payment_requests_refund_needed_idx ON payment_requests (id) WHERE status = 'refund_needed';

ALTER TABLE payments DROP CONSTRAINT payments_method_check;
ALTER TABLE payments ADD CONSTRAINT payments_method_check CHECK (method IN ('cash', 'bank_transfer', 'kasera'));
