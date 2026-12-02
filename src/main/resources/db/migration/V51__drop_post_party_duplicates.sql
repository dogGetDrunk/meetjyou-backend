-- Party-first model: a post is an optional listing attached to an existing party (at most one).
-- Capacity, itinerary, destination and region/place live on the party only, so the copies on post go.
-- One ALTER: InnoDB atomic DDL, so a failure (e.g. a party that already has two posts) leaves nothing
-- behind and `flyway repair` + redeploy resumes here.
ALTER TABLE post
    DROP CHECK chk_post_single_place,
    DROP FOREIGN KEY fk_post_region,
    DROP FOREIGN KEY fk_post_place,
    DROP COLUMN itin_start,
    DROP COLUMN itin_finish,
    DROP COLUMN location,
    DROP COLUMN capacity,
    DROP COLUMN region_code,
    DROP COLUMN place_id,
    DROP COLUMN tour_content_id,
    ADD CONSTRAINT uk_post_party UNIQUE (party_id);
