-- report: tickets sold and refunded per day and route, kept up to date by events
CREATE TABLE daily_sales (
    sales_date date NOT NULL
    , route_id uuid NOT NULL REFERENCES routes (id)
    , tickets_sold integer NOT NULL DEFAULT 0
    , tickets_refunded integer NOT NULL DEFAULT 0
    , sales_amount bigint NOT NULL DEFAULT 0
    , refund_amount bigint NOT NULL DEFAULT 0
    , PRIMARY KEY (sales_date, route_id)
);
