package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyRepository
import com.dogGetDrunk.meetjyou.notification.preference.UserNotificationPreferenceRepository
import com.dogGetDrunk.meetjyou.preference.UserPreferenceRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

/**
 * Final step of withdrawal: once the grace period is over the account can no longer be restored,
 * so everything that only served this user goes, and what others still rely on stays.
 *
 * Deleted:
 * - social accounts, so the same provider identity can sign up again as a new user
 * - preferences, notification settings, idempotency keys and sessions (refresh and push tokens):
 *   per-user data with no use once the account is gone
 * - the remaining party records (rejected, left, banned) and the plans, markers included, that no
 *   party or post links to: activity that served only this user
 * - the profile image, deleted earlier by [WithdrawnUserPurgeScheduler] outside the transaction
 *
 * Kept:
 * - the user row itself, anonymized in place: posts, parties and chats point at it
 * - terms agreements, as evidence of consent, and post view logs, as service usage records
 * - plans linked to a party or post, until the team decides what to do with them
 */
@Service
class WithdrawnUserPurgeService(
    private val userRepository: UserRepository,
    private val userPreferenceRepository: UserPreferenceRepository,
    private val userSessionRevoker: UserSessionRevoker,
    private val notificationPreferenceRepository: UserNotificationPreferenceRepository,
    private val idempotencyKeyRepository: IdempotencyKeyRepository,
    private val activityPurger: WithdrawnUserActivityPurger,
) {
    private val log = LoggerFactory.getLogger(WithdrawnUserPurgeService::class.java)

    @Transactional(readOnly = true)
    fun findPurgeTargets(now: Instant): List<User> {
        val cutoff = now.minus(User.WITHDRAWAL_GRACE_PERIOD)
        return userRepository.findAllByStatusAndWithdrawnAtLessThanEqual(UserStatus.DELETED, cutoff)
    }

    /** Re-checks each target inside the transaction instead of trusting the earlier read. */
    @Transactional
    fun purge(userIds: Collection<Long>, now: Instant): Int {
        val targets = userRepository.findAllById(userIds)
            .filter { it.status == UserStatus.DELETED && !it.isRestorable(now) }
        if (targets.isEmpty()) return 0

        val targetIds = targets.map { it.id }
        userRepository.deleteSocialAccountsByUserIdIn(targetIds)
        userPreferenceRepository.deleteAllByUserIdIn(targetIds)
        userSessionRevoker.deleteAll(targetIds)
        // Per-user settings and request keys. Kept on purpose: terms agreements (consent evidence)
        // and post view logs (service usage records), both retained under the withdrawal policy.
        notificationPreferenceRepository.deleteAllByUserIdIn(targetIds)
        idempotencyKeyRepository.deleteAllByUserIdIn(targetIds)
        activityPurger.deletePartyRecordsAndUnlinkedPlans(targetIds)
        targets.forEach { it.anonymize() }

        log.info("Purged withdrawn users. count={}, uuids={}", targets.size, targets.map { it.uuid })
        return targets.size
    }
}
