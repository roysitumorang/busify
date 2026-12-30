-- events already handled: Kafka may deliver an event twice, its effect must happen once
CREATE TABLE processed_events (
    event_id uuid NOT NULL PRIMARY KEY
    , processed_at bigint NOT NULL
);

CREATE INDEX processed_events_processed_at_idx ON processed_events (processed_at);
