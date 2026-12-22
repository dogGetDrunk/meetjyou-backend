-- One status column: completed used to be progress_status = 'COMPLETED' next to a closed status. Any other
-- progress value said nothing the status does not. The update can run again, so a failed ALTER can be retried.
-- After this the previous image cannot run on the schema (accepted, brick 20261222-post-visibility intent).
UPDATE post SET status = 'COMPLETED' WHERE progress_status = 'COMPLETED';

-- is_public = FALSE leaves a post out of the lounge and the host's profile; existing posts stay listed.
-- The new index serves the lounge page and its count; the admin list still orders by the old one.
ALTER TABLE post
    DROP COLUMN progress_status,
    ADD COLUMN is_public BOOLEAN NOT NULL DEFAULT TRUE,
    ADD INDEX idx_post_lounge (hidden, is_public, created_at);
