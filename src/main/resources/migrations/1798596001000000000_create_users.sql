CREATE TABLE users (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , username text COLLATE case_insensitive NOT NULL
    , full_name text COLLATE case_insensitive NOT NULL
    , role text NOT NULL
    , password_hash text NOT NULL
    -- the employee this account belongs to; the foreign key comes with the table employees
    , employee_id uuid
    , failed_attempts integer NOT NULL DEFAULT 0
    , locked_until bigint
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    -- soft deletion: a deleted row leaves every list, but what refers to it stays readable
    , deleted_by uuid REFERENCES users (id)
    , deleted_at bigint
    , CONSTRAINT users_role_check CHECK (role IN ('owner', 'ticketing', 'mechanic', 'hr', 'driver'))
);

CREATE UNIQUE INDEX users_username_key ON users (username) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX users_employee_id_key ON users (employee_id) WHERE deleted_at IS NULL;
