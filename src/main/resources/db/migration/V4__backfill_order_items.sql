
-- V4: Backfill historical orders into order_items

LOCK TABLE orders, products, order_items
    IN SHARE ROW EXCLUSIVE MODE;

-- Validate legacy data before migration

DO $$
BEGIN
    IF EXISTS (
        SELECT o.id
        FROM orders o
        LEFT JOIN products p
            ON o.product_name = p.name
        GROUP BY o.id
        HAVING COUNT(p.id) <> 1
    ) THEN
        RAISE EXCEPTION
            'Migration aborted: invalid product mapping';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM orders
        WHERE quantity <= 0
            OR ROUND(
                total_price / NULLIF(quantity, 0), 2
            ) * quantity <> total_price
    ) THEN
        RAISE EXCEPTION
            'Migration aborted: invalid monetary data';
    END IF;

    IF EXISTS (SELECT 1 FROM order_items) THEN
        RAISE EXCEPTION
            'Migration aborted: order_items is not empty';
    END IF;
END $$;

-- Migrate legacy order data

INSERT INTO order_items (
    order_id,
    product_id,
    product_name,
    quantity,
    unit_price,
    subtotal
)
SELECT
    o.id,
    p.id,
    o.product_name,
    o.quantity,
    ROUND(o.total_price / o.quantity, 2),
    o.total_price
FROM orders o
JOIN products p
    ON o.product_name = p.name;

-- Verify migration consistency

DO $$
BEGIN
    IF (SELECT COUNT(*) FROM orders)
        <> (SELECT COUNT(*) FROM order_items)
    THEN
        RAISE EXCEPTION
            'Migration aborted: record count mismatch';
    END IF;

    IF EXISTS (
        SELECT o.id
        FROM orders o
        LEFT JOIN order_items oi
            ON o.id = oi.order_id
        GROUP BY o.id, o.total_price
        HAVING SUM(oi.subtotal)
            IS DISTINCT FROM o.total_price
    ) THEN
        RAISE EXCEPTION
            'Migration aborted: order total mismatch';
    END IF;
END $$;
