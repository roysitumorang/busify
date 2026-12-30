-- messages for everyone with a role, such as "KIR of BK 1234 AA expires on 2027-01-15"
CREATE TABLE notifications (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , role text NOT NULL
    , kind text NOT NULL
    , title text NOT NULL
    , body text NOT NULL
    -- what it is about: a bus document, a driving licence, a service schedule, a spare part
    , record_id uuid NOT NULL
    -- the due date or service number it warns about, so that the same warning is sent once
    , occasion text NOT NULL
    , created_at bigint NOT NULL
    , read_by uuid REFERENCES users (id)
    , read_at bigint
    , CONSTRAINT notifications_occasion_key UNIQUE (record_id, kind, occasion)
);

CREATE INDEX notifications_role_idx ON notifications (role, id);
