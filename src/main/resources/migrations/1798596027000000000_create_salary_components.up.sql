-- allowances and deductions of an employee, on top of the contract's base salary
CREATE TABLE salary_components (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , employee_id uuid NOT NULL REFERENCES employees (id)
    , name text COLLATE case_insensitive NOT NULL
    , kind text NOT NULL
    -- monthly: once; per_day: times the days attended; per_trip: times the trips finished as crew
    , calculation text NOT NULL
    , amount bigint NOT NULL
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    -- soft deletion: a deleted row leaves every list, but what refers to it stays readable
    , deleted_by uuid REFERENCES users (id)
    , deleted_at bigint
    , CONSTRAINT salary_components_kind_check CHECK (kind IN ('allowance', 'deduction'))
    , CONSTRAINT salary_components_calculation_check CHECK (calculation IN ('monthly', 'per_day', 'per_trip'))
    , CONSTRAINT salary_components_amount_check CHECK (amount > 0)
);

CREATE UNIQUE INDEX salary_components_name_key ON salary_components (employee_id, name) WHERE deleted_at IS NULL;
