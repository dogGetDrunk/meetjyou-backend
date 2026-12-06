-- One login session (token family) per session_id: issued at login or sign-up and inherited on
-- every rotation, so reuse detection and logout can revoke that session alone. Rows issued
-- before this migration stay NULL and keep the user-wide revocation until they expire (30 days).
ALTER TABLE refresh_token
    ADD COLUMN session_id CHAR(36) NULL,
    ADD INDEX idx_refresh_token_session_id (session_id);
