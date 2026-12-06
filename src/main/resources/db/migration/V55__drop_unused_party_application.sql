-- The initial schema still carries a party_application table (title, body, status, user_id) from an
-- application design abandoned in early 2025: no code has used it since, and it holds no data. V56
-- creates the join-application table under that name, so the old one goes first, in a migration of
-- its own: a rerun of V56 after a partial failure must never drop the new table again.
DROP TABLE IF EXISTS party_application;
