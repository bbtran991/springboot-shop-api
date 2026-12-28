-- V2: Refactor monetary columns to exact decimal types

ALTER TABLE products
    ALTER COLUMN price
    TYPE NUMERIC(12, 2)
    USING ROUND(price::numeric, 2);

ALTER TABLE orders
    ALTER COLUMN total_price
    TYPE NUMERIC(12, 2)
    USING ROUND(total_price::numeric, 2);