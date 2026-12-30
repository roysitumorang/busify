CREATE TABLE payslips (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , payroll_id uuid NOT NULL REFERENCES payrolls (id) ON DELETE CASCADE
    , employee_id uuid NOT NULL REFERENCES employees (id)
    , attended_days integer NOT NULL
    , trip_count integer NOT NULL
    , unpaid_leave_days integer NOT NULL
    , gross_pay bigint NOT NULL
    , total_deductions bigint NOT NULL
    , net_pay bigint GENERATED ALWAYS AS (gross_pay - total_deductions) STORED
    -- how the amounts were reached: [{"name", "kind", "quantity", "rate", "amount"}]
    , lines jsonb NOT NULL
    , created_at bigint NOT NULL
    , CONSTRAINT payslips_employee_key UNIQUE (payroll_id, employee_id)
);

CREATE INDEX payslips_employee_id_idx ON payslips (employee_id, id);
