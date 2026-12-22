-- Synthetic ownership closure.
-- A synthetic user is a KAKAO social account whose external id starts with "loadtest-" (real Kakao ids
-- are numeric). Every row owned by such a user, or hanging off a row it owns, is synthetic.
-- The id sets are copied once per run into session temporary tables: they stay fixed while the run
-- deletes the rows they were computed from, so the final check still knows what was synthetic.
-- MySQL cannot open one temporary table twice in a statement, so no statement below reads the same
-- lt_fake_* table twice.

-- name: drop-closure
DROP TEMPORARY TABLE IF EXISTS lt_fake_user, lt_fake_post, lt_fake_plan

-- name: create-fake-user
CREATE TEMPORARY TABLE lt_fake_user (id INT PRIMARY KEY)

-- name: fill-fake-user
INSERT INTO lt_fake_user
SELECT user_id FROM user_social_account
WHERE provider = 'KAKAO' AND external_id LIKE 'loadtest-%'

-- name: create-fake-post
CREATE TEMPORARY TABLE lt_fake_post (id INT PRIMARY KEY)

-- The post is the companion. Its owner is the HOST membership: a hidden post has no author.
-- name: fill-fake-post-by-host
INSERT IGNORE INTO lt_fake_post
SELECT post_id FROM companion_member
WHERE role = 'HOST' AND user_id IN (SELECT id FROM lt_fake_user)

-- name: fill-fake-post-by-author
INSERT IGNORE INTO lt_fake_post
SELECT id FROM post
WHERE author_id IN (SELECT id FROM lt_fake_user)

-- name: create-fake-plan
CREATE TEMPORARY TABLE lt_fake_plan (id INT PRIMARY KEY)

-- name: fill-fake-plan
INSERT INTO lt_fake_plan
SELECT id FROM plan
WHERE owner_id IN (SELECT id FROM lt_fake_user)

-- name: fake-post-ids
SELECT id FROM lt_fake_post ORDER BY id

-- name: fake-user-ids
SELECT id FROM lt_fake_user ORDER BY id

-- Per-table predicates: "fake.<table>" selects the synthetic rows of that table.
-- "real-owned.<table>" selects the synthetic rows a real user created (a real applicant on a synthetic
-- post, a real sender in a synthetic room, ...): deleted with their synthetic parent, reported apart.

-- name: fake.user
id IN (SELECT id FROM lt_fake_user)

-- name: fake.user_social_account
user_id IN (SELECT id FROM lt_fake_user)

-- name: fake.user_preference
user_id IN (SELECT id FROM lt_fake_user)

-- name: fake.user_terms
user_id IN (SELECT id FROM lt_fake_user)

-- name: fake.user_notification_preference
user_id IN (SELECT id FROM lt_fake_user)

-- name: fake.refresh_token
user_id IN (SELECT id FROM lt_fake_user)

-- name: fake.push_token
user_id IN (SELECT id FROM lt_fake_user)

-- name: fake.notification
user_id IN (SELECT id FROM lt_fake_user)

-- name: fake.notification_outbox
user_id IN (SELECT id FROM lt_fake_user)

-- name: fake.idempotency_key
user_id IN (SELECT id FROM lt_fake_user)

-- name: fake.plan
id IN (SELECT id FROM lt_fake_plan)

-- name: fake.marker
plan_id IN (SELECT id FROM lt_fake_plan)

-- name: fake.companion_plan
post_id IN (SELECT id FROM lt_fake_post)

-- name: fake.companion_plan_marker
companion_plan_id IN (SELECT id FROM companion_plan WHERE post_id IN (SELECT id FROM lt_fake_post))

-- name: fake.chat_room
post_id IN (SELECT id FROM lt_fake_post)

-- name: fake.post
id IN (SELECT id FROM lt_fake_post)

-- name: real-owned.post
id IN (SELECT id FROM lt_fake_post) AND author_id NOT IN (SELECT id FROM lt_fake_user)

-- name: fake.comp_preference
post_id IN (SELECT id FROM lt_fake_post)

-- name: fake.post_view_counts
post_id IN (SELECT id FROM lt_fake_post)

-- name: fake.post_view_logs
post_id IN (SELECT id FROM lt_fake_post) OR user_id IN (SELECT id FROM lt_fake_user)

-- name: real-owned.post_view_logs
post_id IN (SELECT id FROM lt_fake_post) AND user_id NOT IN (SELECT id FROM lt_fake_user)

-- name: fake.chat_message
room_id IN (SELECT room_id FROM chat_room WHERE post_id IN (SELECT id FROM lt_fake_post)) OR sender_id IN (SELECT id FROM lt_fake_user)

-- name: real-owned.chat_message
room_id IN (SELECT room_id FROM chat_room WHERE post_id IN (SELECT id FROM lt_fake_post)) AND sender_id NOT IN (SELECT id FROM lt_fake_user)

-- name: fake.chat_participant
room_id IN (SELECT room_id FROM chat_room WHERE post_id IN (SELECT id FROM lt_fake_post)) OR user_id IN (SELECT id FROM lt_fake_user)

-- name: real-owned.chat_participant
room_id IN (SELECT room_id FROM chat_room WHERE post_id IN (SELECT id FROM lt_fake_post)) AND user_id NOT IN (SELECT id FROM lt_fake_user)

-- name: fake.companion_member
post_id IN (SELECT id FROM lt_fake_post) OR user_id IN (SELECT id FROM lt_fake_user)

-- name: real-owned.companion_member
post_id IN (SELECT id FROM lt_fake_post) AND user_id NOT IN (SELECT id FROM lt_fake_user)

-- name: fake.companion_application
post_id IN (SELECT id FROM lt_fake_post) OR applicant_id IN (SELECT id FROM lt_fake_user)

-- name: real-owned.companion_application
post_id IN (SELECT id FROM lt_fake_post) AND applicant_id NOT IN (SELECT id FROM lt_fake_user)
