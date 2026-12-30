-- events waiting to be sent to Kafka, written in the same transaction as the change they tell about
CREATE TABLE outbox_events (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , topic text NOT NULL
    , name text NOT NULL
    , record_id uuid NOT NULL
    -- how many times a consumer failed on it
    , attempts integer NOT NULL DEFAULT 0
    , last_error text
    , occurred_at bigint NOT NULL
    -- not sent before this time: a failed event waits here for its next attempt
    , available_at bigint NOT NULL
);

CREATE INDEX outbox_events_available_at_idx ON outbox_events (available_at, id);
