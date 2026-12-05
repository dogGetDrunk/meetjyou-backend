-- At most one ACTIVE terms row per type. active_type holds `type` while the row is ACTIVE and NULL
-- otherwise; a UNIQUE index allows any number of NULLs, so INACTIVE (or any future non-ACTIVE) rows
-- never collide. Two concurrent publishes of the same type that both read the same previous state
-- used to leave two ACTIVE rows, after which every single-row ACTIVE lookup failed.
-- Requires that no type has two ACTIVE rows (checked on production 2026-12-05: none).
ALTER TABLE terms
    ADD COLUMN active_type VARCHAR(30) GENERATED ALWAYS AS (CASE WHEN status = 'ACTIVE' THEN type END) VIRTUAL,
    ADD UNIQUE KEY uk_terms_active_type (active_type);
