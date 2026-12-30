package com.dogGetDrunk.meetjyou.common.exception

import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipant
import com.dogGetDrunk.meetjyou.notification.preference.UserNotificationPreference
import com.dogGetDrunk.meetjyou.notification.push.PushToken
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.preference.CompPreference
import com.dogGetDrunk.meetjyou.preference.UserPreference
import com.dogGetDrunk.meetjyou.terms.Terms
import com.dogGetDrunk.meetjyou.version.AppVersion
import org.springframework.dao.DataIntegrityViolationException

/**
 * Unique indexes a concurrent request can lose on a path with no translation of its own: the
 * existence check passed for both requests, the index decided. Names must match the Flyway
 * migrations. An unlisted constraint (or FK / NOT NULL violation) is a bug and stays a 500.
 *
 * Paths that settle their race themselves (sign-up, nickname, social link, idempotency keys)
 * catch the violation before it reaches here.
 */
object UniqueConstraintConflicts {

    private val ERROR_CODE_BY_CONSTRAINT = mapOf(
        // The membership an approve inserts. Approves of one post serialize on its row lock, so this only
        // guards; a retry sees the accepted application and succeeds.
        CompanionMember.UNIQUE_USER_POST to ErrorCode.CONCURRENT_REQUEST_CONFLICT,
        UserPreference.UNIQUE_USER_PREFERENCE to ErrorCode.CONCURRENT_REQUEST_CONFLICT,
        UserNotificationPreference.UNIQUE_USER_TYPE to ErrorCode.CONCURRENT_REQUEST_CONFLICT,
        // Retrying finds the winner's row: the token is re-owned, the room entry is a no-op.
        PushToken.UNIQUE_TOKEN to ErrorCode.CONCURRENT_REQUEST_CONFLICT,
        ChatParticipant.UNIQUE_USER_ROOM to ErrorCode.CONCURRENT_REQUEST_CONFLICT,
        // Two edits of the same post replacing its companion preferences at once.
        CompPreference.UNIQUE_POST_PREFERENCE to ErrorCode.CONCURRENT_REQUEST_CONFLICT,
        // Admin writes: the existence check already returns these codes, this covers the race.
        Terms.UNIQUE_TYPE_VERSION to ErrorCode.DUPLICATE_TERMS_VERSION,
        AppVersion.UNIQUE_VERSION_PLATFORM to ErrorCode.DUPLICATE_VERSION,
        // Two publishes of the same type that read the same previous ACTIVE row: the loser is refused.
        Terms.UNIQUE_ACTIVE_TYPE to ErrorCode.CONCURRENT_REQUEST_CONFLICT,
    )

    val constraintNames: Set<String> = ERROR_CODE_BY_CONSTRAINT.keys

    fun errorCodeFor(e: DataIntegrityViolationException): ErrorCode? =
        e.violatedConstraintName()?.let(ERROR_CODE_BY_CONSTRAINT::get)
}
