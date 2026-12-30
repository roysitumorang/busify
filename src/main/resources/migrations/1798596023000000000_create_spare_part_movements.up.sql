-- every change of the stock; the sum of the quantities is spare_parts.stock_quantity
CREATE TABLE spare_part_movements (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , spare_part_id uuid NOT NULL REFERENCES spare_parts (id)
    , movement_type text NOT NULL
    -- positive into the stock, negative out of it
    , quantity integer NOT NULL
    , unit_cost bigint NOT NULL
    , work_order_id uuid REFERENCES work_orders (id)
    , note text
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , CONSTRAINT spare_part_movements_movement_type_check
        CHECK (movement_type IN ('purchase', 'adjustment', 'usage', 'return'))
    , CONSTRAINT spare_part_movements_quantity_check CHECK (quantity <> 0)
);

CREATE INDEX spare_part_movements_spare_part_id_idx ON spare_part_movements (spare_part_id, id);
CREATE INDEX spare_part_movements_work_order_id_idx ON spare_part_movements (work_order_id) WHERE work_order_id IS NOT NULL;
