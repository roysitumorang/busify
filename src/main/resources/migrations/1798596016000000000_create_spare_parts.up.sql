CREATE TABLE spare_parts (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , sku text COLLATE case_insensitive NOT NULL
    , name text COLLATE case_insensitive NOT NULL
    , unit text NOT NULL
    , stock_quantity integer NOT NULL DEFAULT 0
    -- a notification goes out when the stock falls below this
    , minimum_quantity integer NOT NULL
    -- moving average of what the stock cost per unit
    , average_cost bigint NOT NULL DEFAULT 0
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    -- soft deletion: a deleted row leaves every list, but what refers to it stays readable
    , deleted_by uuid REFERENCES users (id)
    , deleted_at bigint
    , CONSTRAINT spare_parts_stock_quantity_check CHECK (stock_quantity >= 0)
);

CREATE UNIQUE INDEX spare_parts_sku_key ON spare_parts (sku) WHERE deleted_at IS NULL;
