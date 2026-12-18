-- Synthetic ownership closure.
-- A synthetic user is a KAKAO social account whose external id starts with "loadtest-" (real Kakao ids
-- are numeric). Every row owned by such a user, or hanging off a row it owns, is synthetic.
-- The id sets are copied once per run into session temporary tables: they stay fixed while the run
-- deletes the rows they were computed from, so the final check still knows what was synthetic.
-- MySQL cannot open one temporary table twice in a statement, so no statement below reads the same
-- lt_fake_* table twice.

-- name: drop-closure
DROP TEMPORARY TABLE IF EXISTS lt_fake_user, lt_fake_party, lt_fake_post, lt_fake_plan

-- name: create-fake-user
CREATE TEMPORARY TABLE lt_fake_user (id INT PRIMARY KEY)

-- name: fill-fake-user
INSERT INTO lt_fake_user
SELECT user_id FROM user_social_account
WHERE provider = 'KAKAO' AND external_id LIKE 'loadtest-%'

-- name: create-fake-party
CREATE TEMPORARY TABLE lt_fake_party (id INT PRIMARY KEY)

-- A party has no owner column: its owner is the HOST membership.
-- name: fill-fake-party-by-host
INSERT IGNORE INTO lt_fake_party
SELECT party_id FROM user_party
WHERE role = 'HOST' AND user_id IN (SELECT id FROM lt_fake_user)

-- name: fill-fake-party-by-post
INSERT IGNORE INTO lt_fake_party
SELECT party_id FROM post
WHERE author_id IN (SELECT id FROM lt_fake_user)

-- name: create-fake-post
CREATE TEMPORARY TABLE lt_fake_post (id INT PRIMARY KEY)

-- name: fill-fake-post
INSERT INTO lt_fake_post
SELECT id FROM post
WHERE author_id IN (SELECT id FROM lt_fake_user) OR party_id IN (SELECT id FROM lt_fake_party)

-- name: create-fake-plan
CREATE TEMPORARY TABLE lt_fake_plan (id INT PRIMARY KEY)

-- name: fill-fake-plan
INSERT INTO lt_fake_plan
SELECT id FROM plan
WHERE owner_id IN (SELECT id FROM lt_fake_user)

-- name: fake-party-ids
SELECT id FROM lt_fake_party ORDER BY id

-- name: fake-user-ids
SELECT id FROM lt_fake_user ORDER BY id

-- Per-table predicates: "fake.<table>" selects the synthetic rows of that table.
-- "real-owned.<table>" selects the synthetic rows a real user created (a real applicant on a synthetic
-- party, a real sender in a synthetic room, ...): deleted with their synthetic parent, reported apart.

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

-- name: fake.party
id IN (SELECT id FROM lt_fake_party)

-- name: fake.party_plan
party_id IN (SELECT id FROM lt_fake_party)

-- name: fake.party_plan_marker
party_plan_id IN (SELECT id FROM party_plan WHERE party_id IN (SELECT id FROM lt_fake_party))

-- name: fake.chat_room
room_id IN (SELECT id FROM lt_fake_party)

-- name: fake.post
id IN (SELECT id FROM lt_fake_post)

-- name: real-owned.post
party_id IN (SELECT id FROM lt_fake_party) AND author_id NOT IN (SELECT id FROM lt_fake_user)

-- name: fake.comp_preference
post_id IN (SELECT id FROM lt_fake_post)

-- name: fake.post_view_counts
post_id IN (SELECT id FROM lt_fake_post)

-- name: fake.post_view_logs
post_id IN (SELECT id FROM lt_fake_post) OR user_id IN (SELECT id FROM lt_fake_user)

-- name: real-owned.post_view_logs
post_id IN (SELECT id FROM lt_fake_post) AND user_id NOT IN (SELECT id FROM lt_fake_user)

-- name: fake.chat_message
room_id IN (SELECT id FROM lt_fake_party) OR sender_id IN (SELECT id FROM lt_fake_user)

-- name: real-owned.chat_message
room_id IN (SELECT id FROM lt_fake_party) AND sender_id NOT IN (SELECT id FROM lt_fake_user)

-- name: fake.chat_participant
room_id IN (SELECT id FROM lt_fake_party) OR user_id IN (SELECT id FROM lt_fake_user)

-- name: real-owned.chat_participant
room_id IN (SELECT id FROM lt_fake_party) AND user_id NOT IN (SELECT id FROM lt_fake_user)

-- name: fake.user_party
party_id IN (SELECT id FROM lt_fake_party) OR user_id IN (SELECT id FROM lt_fake_user)

-- name: real-owned.user_party
party_id IN (SELECT id FROM lt_fake_party) AND user_id NOT IN (SELECT id FROM lt_fake_user)

-- name: fake.party_application
party_id IN (SELECT id FROM lt_fake_party) OR applicant_id IN (SELECT id FROM lt_fake_user)

-- name: real-owned.party_application
party_id IN (SELECT id FROM lt_fake_party) AND applicant_id NOT IN (SELECT id FROM lt_fake_user)
