-- Cleanup of the synthetic closure (closure.sql). "(:list)" is expanded to one placeholder per id.
-- Post phase: one transaction per chunk of synthetic post ids removes each post (a companion) with
-- everything hanging off it, so an interrupted run leaves whole companions and a rerun finds the rest
-- by their HOST.

-- name: post.chat_message
DELETE FROM chat_message WHERE room_id IN (SELECT room_id FROM chat_room WHERE post_id IN (:list))

-- name: post.chat_participant
DELETE FROM chat_participant WHERE room_id IN (SELECT room_id FROM chat_room WHERE post_id IN (:list))

-- name: post.chat_room
DELETE FROM chat_room WHERE post_id IN (:list)

-- name: post.companion_application
DELETE FROM companion_application WHERE post_id IN (:list)

-- name: post.companion_member
DELETE FROM companion_member WHERE post_id IN (:list)

-- name: post.companion_plan_marker
DELETE FROM companion_plan_marker WHERE companion_plan_id IN (SELECT id FROM companion_plan WHERE post_id IN (:list))

-- name: post.companion_plan
DELETE FROM companion_plan WHERE post_id IN (:list)

-- name: post.post_view_logs
DELETE FROM post_view_logs WHERE post_id IN (:list)

-- name: post.post_view_counts
DELETE FROM post_view_counts WHERE post_id IN (:list)

-- name: post.comp_preference
DELETE FROM comp_preference WHERE post_id IN (:list)

-- name: post.post
DELETE FROM post WHERE id IN (:list)

-- User phase: one transaction per chunk of synthetic user ids removes what the users still own
-- outside synthetic companions (rows on real posts and in real rooms), their plans, their account rows
-- and the user rows themselves. The user row goes last: every other table here references it.

-- name: user.chat_message
DELETE FROM chat_message WHERE sender_id IN (:list)

-- name: user.chat_participant
DELETE FROM chat_participant WHERE user_id IN (:list)

-- name: user.companion_application
DELETE FROM companion_application WHERE applicant_id IN (:list)

-- name: user.companion_member
DELETE FROM companion_member WHERE user_id IN (:list)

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

-- Blocker: a state where deleting the closure would damage real data. Cleanup refuses and lists it.
-- A synthetic user still JOINED in a real companion: removing the membership would leave that post's
-- joined count wrong.
-- name: blocker.joined-real-companion
SELECT CONCAT('companion_member id=', id, ' user=', user_id, ' post=', post_id, ': synthetic user is a JOINED member of a real companion')
FROM companion_member
WHERE member_status = 'JOINED'
  AND user_id IN (SELECT id FROM lt_fake_user)
  AND post_id NOT IN (SELECT id FROM lt_fake_post)
