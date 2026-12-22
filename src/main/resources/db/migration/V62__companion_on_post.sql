-- The post becomes the root of a companion (동행): itinerary, capacity, destination, joined count and
-- progress move onto the post, and members, applications, the plan copy and the chat room point at it.
-- Old party data is deleted, not copied: the service is not in operation yet and holds test rows only.
-- Accounts, personal plans, their markers and plan creation keys stay.
--
-- DDL cannot be rolled back and this file is not meant to be rerun: after a failure, fix the schema by
-- hand and repair the Flyway history. An older application image cannot run on the new schema.

-- 1. Rows. The creation keys point at parties and posts that no longer exist.
DELETE FROM comp_preference;
DELETE FROM post_view_counts;
DELETE FROM post_view_logs;
DELETE FROM post;
DELETE FROM idempotency_key WHERE scope IN ('CREATE_PARTY', 'CREATE_POST');

-- 2. Children of party, deepest first. The chat tables are recreated instead of altered: their foreign
-- key names are generated ones, and production was baselined at V1, so those names are not known there.
DROP TABLE chat_participant;
DROP TABLE chat_message;
DROP TABLE chat_room;
DROP TABLE party_plan_marker;
DROP TABLE party_plan;
DROP TABLE party_application;
DROP TABLE user_party;

-- 3. post. Its foreign keys to party and plan are looked up for the same reason; none, one or several work.
SET @drop_post_fks = (
    SELECT IF(
        COUNT(*) > 0,
        CONCAT('ALTER TABLE post ', GROUP_CONCAT(DISTINCT CONCAT('DROP FOREIGN KEY `', CONSTRAINT_NAME, '`'))),
        'DO 0'
    )
    FROM information_schema.KEY_COLUMN_USAGE
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'post'
      AND COLUMN_NAME IN ('party_id', 'plan_id')
      AND REFERENCED_TABLE_NAME IS NOT NULL
);
PREPARE stmt FROM @drop_post_fks;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

ALTER TABLE post
    DROP INDEX uk_post_party,
    DROP INDEX idx_post_created_at,
    DROP COLUMN party_id,
    DROP COLUMN plan_id,
    ADD COLUMN legacy_party_uuid CHAR(36)    NOT NULL,
    ADD COLUMN hidden            BOOLEAN     NOT NULL DEFAULT FALSE,
    ADD COLUMN itin_start        TIMESTAMP   NOT NULL,
    ADD COLUMN itin_finish       TIMESTAMP   NOT NULL,
    ADD COLUMN destination       VARCHAR(50) NOT NULL,
    ADD COLUMN joined            INT         NOT NULL,
    ADD COLUMN capacity          INT         NOT NULL,
    ADD COLUMN progress_status   VARCHAR(30) NOT NULL DEFAULT 'PLANNING',
    ADD COLUMN region_code       VARCHAR(5)  NOT NULL DEFAULT '00',
    ADD COLUMN place_id          BIGINT      NULL,
    ADD COLUMN tour_content_id   VARCHAR(20) NULL,
    ADD CONSTRAINT uk_post_legacy_party_uuid UNIQUE (legacy_party_uuid),
    ADD CONSTRAINT fk_post_region FOREIGN KEY (region_code) REFERENCES region (code),
    ADD CONSTRAINT fk_post_place FOREIGN KEY (place_id) REFERENCES place (id),
    ADD CONSTRAINT chk_post_single_place CHECK (place_id IS NULL OR tour_content_id IS NULL),
    ADD INDEX idx_post_hidden_created_at (hidden, created_at);

-- 4. party, with its unmapped notice and plan columns.
DROP TABLE party;

-- 5. What hangs on a post. None of these foreign keys cascades: CompanionBulkDeleter deletes in order.
CREATE TABLE companion_member
(
    id                   INT AUTO_INCREMENT PRIMARY KEY,
    role                 VARCHAR(10) NOT NULL,
    joined_at            TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    member_status        VARCHAR(20) NOT NULL DEFAULT 'JOINED',
    status_changed_at    TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_read_message_id BIGINT      NULL,
    post_id              INT         NOT NULL,
    user_id              INT         NOT NULL,
    CONSTRAINT uk_companion_member_user_post UNIQUE (user_id, post_id),
    CONSTRAINT fk_companion_member_post FOREIGN KEY (post_id) REFERENCES post (id),
    CONSTRAINT fk_companion_member_user FOREIGN KEY (user_id) REFERENCES user (id),
    INDEX idx_companion_member_post_user (post_id, user_id)
);

CREATE TABLE companion_application
(
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    post_id           INT          NOT NULL,
    applicant_id      INT          NOT NULL,
    status            VARCHAR(10)  NOT NULL,
    note              VARCHAR(500) NULL,
    applied_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status_changed_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    host_read         BOOLEAN      NOT NULL DEFAULT TRUE,
    applicant_read    BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_companion_application_post FOREIGN KEY (post_id) REFERENCES post (id),
    CONSTRAINT fk_companion_application_applicant FOREIGN KEY (applicant_id) REFERENCES user (id),
    INDEX idx_companion_application_post_status (post_id, status),
    INDEX idx_companion_application_applicant_post (applicant_id, post_id)
);

CREATE TABLE companion_plan
(
    id              INT AUTO_INCREMENT PRIMARY KEY,
    uuid            CHAR(36)       NOT NULL,
    post_id         INT            NOT NULL,
    title           VARCHAR(20)    NOT NULL,
    destination     VARCHAR(50)    NOT NULL,
    center_lat      DECIMAL(10, 8) NOT NULL,
    center_lng      DECIMAL(11, 8) NOT NULL,
    region_code     VARCHAR(5)     NOT NULL DEFAULT '00',
    place_id        BIGINT         NULL,
    tour_content_id VARCHAR(20)    NULL,
    notice          TEXT           NULL,
    created_at      TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_companion_plan_uuid UNIQUE (uuid),
    CONSTRAINT uk_companion_plan_post UNIQUE (post_id),
    CONSTRAINT fk_companion_plan_post FOREIGN KEY (post_id) REFERENCES post (id),
    CONSTRAINT fk_companion_plan_region FOREIGN KEY (region_code) REFERENCES region (code),
    CONSTRAINT fk_companion_plan_place FOREIGN KEY (place_id) REFERENCES place (id),
    CONSTRAINT chk_companion_plan_single_place CHECK (place_id IS NULL OR tour_content_id IS NULL)
);

CREATE TABLE companion_plan_marker
(
    id                INT AUTO_INCREMENT PRIMARY KEY,
    uuid              CHAR(36)       NOT NULL,
    companion_plan_id INT            NOT NULL,
    lat               DECIMAL(10, 8) NOT NULL,
    lng               DECIMAL(11, 8) NOT NULL,
    date              TIMESTAMP      NOT NULL,
    day_num           INT            NOT NULL,
    idx               INT            NOT NULL,
    place             VARCHAR(100)   NOT NULL,
    place_id          BIGINT         NULL,
    tour_content_id   VARCHAR(20)    NULL,
    CONSTRAINT uk_companion_plan_marker_uuid UNIQUE (uuid),
    CONSTRAINT fk_companion_plan_marker_plan FOREIGN KEY (companion_plan_id) REFERENCES companion_plan (id),
    CONSTRAINT fk_companion_plan_marker_place FOREIGN KEY (place_id) REFERENCES place (id),
    CONSTRAINT chk_companion_plan_marker_single_place CHECK (place_id IS NULL OR tour_content_id IS NULL),
    INDEX idx_companion_plan_marker_plan_day_idx (companion_plan_id, day_num, idx)
);

CREATE TABLE chat_room
(
    room_id INT AUTO_INCREMENT PRIMARY KEY,
    uuid    CHAR(36) NOT NULL,
    post_id INT      NOT NULL,
    CONSTRAINT uk_chat_room_uuid UNIQUE (uuid),
    CONSTRAINT uk_chat_room_post UNIQUE (post_id),
    CONSTRAINT fk_chat_room_post FOREIGN KEY (post_id) REFERENCES post (id)
);

CREATE TABLE chat_message
(
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    uuid              CHAR(36)      NOT NULL,
    room_id           INT           NOT NULL,
    sender_id         INT           NOT NULL,
    body              VARCHAR(1000) NOT NULL,
    created_at        TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    client_message_id CHAR(36)      NULL,
    CONSTRAINT uk_chat_message_uuid UNIQUE (uuid),
    CONSTRAINT uk_chat_message_room_sender_client_id UNIQUE (room_id, sender_id, client_message_id),
    CONSTRAINT fk_chat_message_room FOREIGN KEY (room_id) REFERENCES chat_room (room_id),
    CONSTRAINT fk_chat_message_sender FOREIGN KEY (sender_id) REFERENCES user (id),
    INDEX idx_chat_message_room_cursor (room_id, created_at DESC, id DESC)
);

CREATE TABLE chat_participant
(
    id      BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    room_id INT NOT NULL,
    CONSTRAINT uk_chat_participant_user_room UNIQUE (user_id, room_id),
    CONSTRAINT fk_chat_participant_user FOREIGN KEY (user_id) REFERENCES user (id),
    CONSTRAINT fk_chat_participant_room FOREIGN KEY (room_id) REFERENCES chat_room (room_id)
);
