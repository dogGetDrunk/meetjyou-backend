-- A marker points at a store (place_id) or a Tour API place (tour_content_id, ADR-0004: only the id), never both.
-- One ALTER: InnoDB atomic DDL, so a failed run leaves nothing behind.
ALTER TABLE marker
    ADD COLUMN place_id BIGINT NULL,
    ADD COLUMN tour_content_id VARCHAR(20) NULL,
    ADD CONSTRAINT fk_marker_place FOREIGN KEY (place_id) REFERENCES place (id),
    ADD CONSTRAINT chk_marker_single_place CHECK (place_id IS NULL OR tour_content_id IS NULL);
