CREATE TABLE payrolls (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    -- the first day of the month
    , period date NOT NULL
    , status text NOT NULL
    , employee_count integer NOT NULL DEFAULT 0
    , total_net_pay bigint NOT NULL DEFAULT 0
    , approved_by uuid REFERENCES users (id)
    , approved_at bigint
    , paid_at bigint
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    , CONSTRAINT payrolls_period_key UNIQUE (period)
    , CONSTRAINT payrolls_period_check CHECK (extract(day FROM period) = 1)
    , CONSTRAINT payrolls_status_check CHECK (status IN ('draft', 'approved', 'paid'))
);
