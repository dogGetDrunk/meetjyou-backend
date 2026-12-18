-- Cleanup of the synthetic closure (closure.sql). "(:list)" is expanded to one placeholder per id.
-- Party phase: one transaction per chunk of synthetic party ids removes each party with everything
-- hanging off it, so an interrupted run leaves whole parties and a rerun finds the rest by their HOST.
-- Every synthetic post belongs to a synthetic party (a synthetic author makes its party synthetic),
-- so the post rows go here too.

-- name: party.chat_message
DELETE FROM chat_message WHERE room_id IN (:list)

-- name: party.chat_participant
DELETE FROM chat_participant WHERE room_id IN (:list)

-- name: party.party_application
DELETE FROM party_application WHERE party_id IN (:list)

-- name: party.post_view_logs
DELETE FROM post_view_logs WHERE post_id IN (SELECT id FROM post WHERE party_id IN (:list))

-- name: party.post_view_counts
DELETE FROM post_view_counts WHERE post_id IN (SELECT id FROM post WHERE party_id IN (:list))

-- name: party.comp_preference
DELETE FROM comp_preference WHERE post_id IN (SELECT id FROM post WHERE party_id IN (:list))

-- name: party.post
DELETE FROM post WHERE party_id IN (:list)

-- name: party.user_party
DELETE FROM user_party WHERE party_id IN (:list)

-- name: party.party_plan_marker
DELETE FROM party_plan_marker WHERE party_plan_id IN (SELECT id FROM party_plan WHERE party_id IN (:list))

-- name: party.party_plan
DELETE FROM party_plan WHERE party_id IN (:list)

-- name: party.chat_room
DELETE FROM chat_room WHERE room_id IN (:list)

-- name: party.party
DELETE FROM party WHERE id IN (:list)

-- User phase: one transaction per chunk of synthetic user ids removes what the users still own
-- outside synthetic parties (rows in real parties, rooms and posts), their plans, their account rows
-- and the user rows themselves. The user row goes last: every other table here references it.

-- name: user.chat_message
DELETE FROM chat_message WHERE sender_id IN (:list)

-- name: user.chat_participant
DELETE FROM chat_participant WHERE user_id IN (:list)

-- name: user.party_application
DELETE FROM party_application WHERE applicant_id IN (:list)

-- name: user.user_party
DELETE FROM user_party WHERE user_id IN (:list)

-- name: user.post_view_logs
DELETE FROM post_view_logs WHERE user_id IN (:list)

-- name: user.marker
DELETE FROM marker WHERE plan_id IN (SELECT id FROM plan WHERE owner_id IN (:list))

-- name: user.plan
DELETE FROM plan WHERE owner_id IN (:list)

-- name: user.user_social_account
DELETE FROM user_social_account WHERE user_id IN (:list)

-- name: user.user_preference
DELETE FROM user_preference WHERE user_id IN (:list)

-- name: user.user_terms
DELETE FROM user_terms WHERE user_id IN (:list)

-- name: user.user_notification_preference
DELETE FROM user_notification_preference WHERE user_id IN (:list)

-- name: user.refresh_token
DELETE FROM refresh_token WHERE user_id IN (:list)

-- name: user.push_token
DELETE FROM push_token WHERE user_id IN (:list)

-- name: user.notification
DELETE FROM notification WHERE user_id IN (:list)

-- name: user.notification_outbox
DELETE FROM notification_outbox WHERE user_id IN (:list)

-- name: user.idempotency_key
DELETE FROM idempotency_key WHERE user_id IN (:list)

-- name: user.user
DELETE FROM `user` WHERE id IN (:list)

-- Blockers: states where deleting the closure would damage real data. Cleanup refuses and lists them.
-- A synthetic user still JOINED in a real party: removing the membership would leave that party's
-- joined count wrong.
-- name: blocker.joined-real-party
SELECT CONCAT('user_party id=', id, ' user=', user_id, ' party=', party_id, ': synthetic user is a JOINED member of a real party')
FROM user_party
WHERE member_status = 'JOINED'
  AND user_id IN (SELECT id FROM lt_fake_user)
  AND party_id NOT IN (SELECT id FROM lt_fake_party)

-- A real party or post linked to a synthetic plan: the foreign key would stop the plan delete.
-- name: blocker.real-party-fake-plan
SELECT CONCAT('party id=', id, ' plan=', plan_id, ': real party links a synthetic plan')
FROM party
WHERE plan_id IN (SELECT id FROM lt_fake_plan)
  AND id NOT IN (SELECT id FROM lt_fake_party)

-- name: blocker.real-post-fake-plan
SELECT CONCAT('post id=', id, ' plan=', plan_id, ': real post links a synthetic plan')
FROM post
WHERE plan_id IN (SELECT id FROM lt_fake_plan)
  AND id NOT IN (SELECT id FROM lt_fake_post)
