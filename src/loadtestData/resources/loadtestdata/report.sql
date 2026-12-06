-- Per-table report statements. They are templates: the tool fills {table} with a cleanup table
-- (CleanupTables), {predicate} with that table's "fake." or "real-owned." predicate from closure.sql,
-- and {keys} with the table's key columns. Nothing else is added to them.

-- name: count-matching
SELECT COUNT(*) FROM {table} WHERE ({predicate})

-- name: count-not-matching
SELECT COUNT(*) FROM {table} WHERE NOT ({predicate})

-- name: keys-not-matching
SELECT CONCAT_WS(':', {keys}) FROM {table} WHERE NOT ({predicate})
