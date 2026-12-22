-- Seed of synthetic data. Every owner is a KAKAO account "loadtest-seed-<n>", so every row below is
-- inside the synthetic closure (closure.sql) and cleanup removes it.

-- name: existing-seed-accounts
SELECT COUNT(*) FROM user_social_account
WHERE provider = 'KAKAO' AND external_id LIKE 'loadtest-seed-%'

-- name: nicknames-in-range
SELECT COUNT(*) FROM `user` WHERE nickname BETWEEN ? AND ?

-- name: preferences
SELECT type, id FROM preference ORDER BY type, id

-- name: top-level-regions
SELECT code FROM region WHERE parent_code IS NULL AND code <> '00' ORDER BY code

-- name: insert.user
INSERT INTO `user` (uuid, nickname, auth_provider, external_id, created_at, last_login_at, updated_at)
VALUES (?, ?, 'KAKAO', ?, ?, ?, ?)

-- name: ids.user
SELECT uuid, id FROM `user` WHERE uuid IN (:list)

-- name: insert.user_social_account
INSERT INTO user_social_account (user_id, provider, external_id) VALUES (?, 'KAKAO', ?)

-- name: insert.user_preference
INSERT INTO user_preference (user_id, preference_id) VALUES (?, ?)

-- name: insert.plan
INSERT INTO plan (uuid, title, itin_start, itin_finish, destination, center_lat, center_lng, owner_id, region_code)
VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)

-- name: ids.plan
SELECT uuid, id FROM plan WHERE uuid IN (:list)

-- name: insert.marker
INSERT INTO marker (uuid, lat, lng, date, day_num, idx, place, memo, plan_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)

-- A companion keeps its own plan (companion_plan), not a link to the host's personal plan.
-- name: insert.companion_plan
INSERT INTO companion_plan (uuid, title, destination, center_lat, center_lng, post_id, region_code)
VALUES (?, ?, ?, ?, ?, ?, ?)

-- name: ids.companion_plan
SELECT uuid, id FROM companion_plan WHERE uuid IN (:list)

-- name: insert.companion_plan_marker
INSERT INTO companion_plan_marker (uuid, lat, lng, date, day_num, idx, place, companion_plan_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?)

-- name: insert.chat_room
INSERT INTO chat_room (post_id, uuid) VALUES (?, ?)

-- name: ids.chat_room
SELECT uuid, room_id AS id FROM chat_room WHERE uuid IN (:list)

-- name: insert.post
INSERT INTO post (uuid, legacy_party_uuid, title, content, created_at, last_edited_at, is_plan_public, author_id,
                  itin_start, itin_finish, destination, joined, capacity, region_code)
VALUES (?, ?, ?, ?, ?, ?, TRUE, ?, ?, ?, ?, ?, ?, ?)

-- name: ids.post
SELECT uuid, id FROM post WHERE uuid IN (:list)

-- name: insert.comp_preference
INSERT INTO comp_preference (post_id, preference_id) VALUES (?, ?)

-- name: insert.post_view_counts
INSERT INTO post_view_counts (post_id, views) VALUES (?, 0)

-- name: insert.companion_member
INSERT INTO companion_member (role, joined_at, member_status, post_id, user_id, status_changed_at)
VALUES (?, ?, 'JOINED', ?, ?, ?)

-- name: insert.chat_participant
INSERT INTO chat_participant (user_id, room_id) VALUES (?, ?)

-- name: insert.companion_application
INSERT INTO companion_application (post_id, applicant_id, status, applied_at, status_changed_at) VALUES (?, ?, ?, ?, ?)

-- name: insert.chat_message
INSERT INTO chat_message (uuid, room_id, sender_id, body, created_at) VALUES (?, ?, ?, ?, ?)

-- name: insert.post_view_logs
INSERT INTO post_view_logs (user_id, post_id, viewed_at) VALUES (?, ?, ?)

-- name: refresh-view-counts
UPDATE post_view_counts c
SET views = (SELECT COUNT(*) FROM post_view_logs l WHERE l.post_id = c.post_id)
WHERE c.post_id IN (:list)

-- MySQL 8 caches information_schema.TABLES sizes for a day; read them fresh after ANALYZE TABLE.
-- name: fresh-table-stats
SET SESSION information_schema_stats_expiry = 0

-- name: data-size
SELECT COALESCE(SUM(data_length + index_length), 0) FROM information_schema.TABLES
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN (:list)

-- name: buffer-pool-size
SELECT @@innodb_buffer_pool_size

-- Refreshes the size statistics read by data-size. {tables} = every cleanup table (CleanupTables).
-- name: analyze-tables
ANALYZE TABLE {tables}
