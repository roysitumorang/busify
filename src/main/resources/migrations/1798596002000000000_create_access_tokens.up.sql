-- the sign-in tokens that still work; signing out deletes the row
CREATE TABLE access_tokens (
    id uuid NOT NULL PRIMARY KEY
    , user_id uuid NOT NULL REFERENCES users (id)
    , created_at bigint NOT NULL
    , expired_at bigint NOT NULL
);

CREATE INDEX access_tokens_user_id_idx ON access_tokens (user_id);
CREATE INDEX access_tokens_expired_at_idx ON access_tokens (expired_at);
