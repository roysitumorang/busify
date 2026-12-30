-- browsers that get push notifications
CREATE TABLE push_targets (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , user_id uuid NOT NULL REFERENCES users (id)
    -- the sign-in that registered the browser: when it ends, however it ends, the browser gets nothing more
    , access_token_id uuid NOT NULL REFERENCES access_tokens (id) ON DELETE CASCADE
    , firebase_installation_id text NOT NULL
    , created_at bigint NOT NULL
    , CONSTRAINT push_targets_firebase_installation_id_key UNIQUE (firebase_installation_id)
);

CREATE INDEX push_targets_user_id_idx ON push_targets (user_id);
CREATE INDEX push_targets_access_token_id_idx ON push_targets (access_token_id);
