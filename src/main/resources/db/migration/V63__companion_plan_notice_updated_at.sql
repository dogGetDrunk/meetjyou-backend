-- When the notice's text last changed; the app compares it with the time it saw last to show a "new notice" dot.
-- NULL = no notice. Microseconds, so the value in the save response equals the one read back later (a plain
-- TIMESTAMP rounds to seconds and the host's own save would look like a newer notice).
-- No backfill: V62 creates companion_plan empty and is released together with this migration.
ALTER TABLE companion_plan ADD COLUMN notice_updated_at TIMESTAMP(6) NULL;
