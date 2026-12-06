-- Every foreign key of the current database, for the schema guard (SchemaGuard.kt).

-- name: foreign-keys
SELECT DISTINCT TABLE_NAME, COLUMN_NAME, REFERENCED_TABLE_NAME
FROM information_schema.KEY_COLUMN_USAGE
WHERE TABLE_SCHEMA = DATABASE() AND REFERENCED_TABLE_NAME IS NOT NULL

-- name: current-database
SELECT DATABASE()
