CREATE TABLE employment_contracts (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , employee_id uuid NOT NULL REFERENCES employees (id)
    , contract_type text NOT NULL
    -- from the first to the last day; without an end for a permanent contract
    , valid_during daterange NOT NULL
    , base_salary bigint NOT NULL
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    , CONSTRAINT employment_contracts_contract_type_check CHECK (contract_type IN ('permanent', 'fixed_term'))
    , CONSTRAINT employment_contracts_base_salary_check CHECK (base_salary >= 0)
    -- one contract at a time per employee
    , CONSTRAINT employment_contracts_overlap UNIQUE (employee_id, valid_during WITHOUT OVERLAPS)
);
