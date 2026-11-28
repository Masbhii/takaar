-- Takaar Ledger & Stock Invariant Checks (PostgreSQL 14+)
-- Every query below MUST return 0 rows (or count = 0) on a healthy database.

-- 1. Cached balance matches ledger sum for every item
SELECT i.id, i.sku, i.quantity AS cached_qty, COALESCE(SUM(m.delta), 0) AS ledger_sum
FROM items i
LEFT JOIN stock_movements m ON m.item_id = i.id
GROUP BY i.id, i.sku, i.quantity
HAVING i.quantity <> COALESCE(SUM(m.delta), 0);

-- 2. balance_after forms an unbroken chain per item ordered by id
SELECT count(*) AS broken_chain_rows
FROM (
    SELECT balance_after - delta AS prev_balance,
           lag(balance_after, 1, 0) OVER (PARTITION BY item_id ORDER BY id) AS expected_prev
    FROM stock_movements
) t
WHERE prev_balance <> expected_prev;

-- 3. No item has negative stock
SELECT count(*) AS negative_stock_items
FROM items
WHERE quantity < 0;

-- 4. At most one OPEN low-stock alert per item
SELECT count(*) AS duplicate_open_alerts
FROM (
    SELECT item_id
    FROM low_stock_events
    WHERE acknowledged_at IS NULL
    GROUP BY item_id
    HAVING count(*) > 1
) t;

-- 5. At most one OPEN opname session globally
SELECT count(*) AS open_opname_sessions
FROM opname_sessions
WHERE status = 'OPEN';
