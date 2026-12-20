-- inventory-service's own table, in its own database (inventory_db). Run at every start: IF NOT EXISTS.
-- product: the product's name, as order-service sends it (case-insensitive lookup through product_key).
CREATE TABLE IF NOT EXISTS stock (
    product_key varchar(100) NOT NULL,
    product     varchar(100) NOT NULL,
    quantity    int          NOT NULL,
    updated_at  timestamp    NOT NULL,
    updated_by  varchar(200) NOT NULL,
    PRIMARY KEY (product_key),
    CHECK (quantity >= 0)
);
