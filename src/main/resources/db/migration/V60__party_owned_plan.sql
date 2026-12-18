-- A party's plan is the party's own copy (83rd weekly meeting, item 5): it belongs to the party aggregate,
-- not to any user, so it gets its own tables instead of an ownerless row in `plan`.
-- Expand step only: party.plan_id, post.plan_id and party.plan_snapshot stay, unmapped, so an image
-- rolled back to the previous release still finds its columns. A later migration drops them.
CREATE TABLE party_plan
(
    id              INT AUTO_INCREMENT PRIMARY KEY,
    uuid            CHAR(36)       NOT NULL,
    party_id        INT            NOT NULL,
    title           VARCHAR(20)    NOT NULL,
    destination     VARCHAR(50)    NOT NULL,
    center_lat      DECIMAL(10, 8) NOT NULL,
    center_lng      DECIMAL(11, 8) NOT NULL,
    region_code     VARCHAR(5)     NOT NULL DEFAULT '00',
    place_id        BIGINT         NULL,
    tour_content_id VARCHAR(20)    NULL,
    created_at      TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_party_plan_uuid UNIQUE (uuid),
    CONSTRAINT uk_party_plan_party UNIQUE (party_id),
    CONSTRAINT fk_party_plan_party FOREIGN KEY (party_id) REFERENCES party (id),
    CONSTRAINT fk_party_plan_region FOREIGN KEY (region_code) REFERENCES region (code),
    CONSTRAINT fk_party_plan_place FOREIGN KEY (place_id) REFERENCES place (id),
    CONSTRAINT chk_party_plan_single_place CHECK (place_id IS NULL OR tour_content_id IS NULL)
);

CREATE TABLE party_plan_marker
(
    id              INT AUTO_INCREMENT PRIMARY KEY,
    uuid            CHAR(36)       NOT NULL,
    party_plan_id   INT            NOT NULL,
    lat             DECIMAL(10, 8) NOT NULL,
    lng             DECIMAL(11, 8) NOT NULL,
    date            TIMESTAMP      NOT NULL,
    day_num         INT            NOT NULL,
    idx             INT            NOT NULL,
    place           VARCHAR(100)   NOT NULL,
    place_id        BIGINT         NULL,
    tour_content_id VARCHAR(20)    NULL,
    CONSTRAINT uk_party_plan_marker_uuid UNIQUE (uuid),
    CONSTRAINT fk_party_plan_marker_plan FOREIGN KEY (party_plan_id) REFERENCES party_plan (id),
    CONSTRAINT fk_party_plan_marker_place FOREIGN KEY (place_id) REFERENCES place (id),
    CONSTRAINT chk_party_plan_marker_single_place CHECK (place_id IS NULL OR tour_content_id IS NULL)
);

CREATE INDEX idx_party_plan_marker_plan_day_idx ON party_plan_marker (party_plan_id, day_num, idx);
