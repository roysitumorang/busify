CREATE TABLE employees (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , position_id uuid NOT NULL REFERENCES positions (id)
    , employee_number text COLLATE case_insensitive NOT NULL
    , full_name text COLLATE case_insensitive NOT NULL
    , national_id_number text NOT NULL
    , birth_date date NOT NULL
    , phone text NOT NULL
    , address text
    , joined_on date NOT NULL
    -- the last working day; null while employed
    , left_on date
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    -- soft deletion: a deleted row leaves every list, but what refers to it stays readable
    , deleted_by uuid REFERENCES users (id)
    , deleted_at bigint
    , CONSTRAINT employees_dates_check CHECK (left_on >= joined_on)
);

CREATE UNIQUE INDEX employees_employee_number_key ON employees (employee_number) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX employees_national_id_number_key ON employees (national_id_number) WHERE deleted_at IS NULL;

ALTER TABLE users ADD CONSTRAINT users_employee_id_fkey FOREIGN KEY (employee_id) REFERENCES employees (id);
