package com.dogGetDrunk.meetjyou.user.dto

import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserStatus

/**
 * How another user appears next to shared content (post author, chat sender, party member,
 * applicant). The single rule every such response uses, so the screens never disagree (#207).
 *
 * Masked from the withdrawal request on (DELETED and PURGED), nickname and photo both: team decision
 * of 2026-11-24, replacing the #207 rule that kept the real nickname during the grace period. Only
 * the display changes; the row keeps its nickname and photo flag, so a restore shows them again.
 */
data class UserDisplay(
    val nickname: String,
    val hasProfileImage: Boolean,
    val isWithdrawn: Boolean,
) {
    companion object {
        // Non-null on purpose: a client that misses the withdrawn case still renders sane text.
        // Parentheses and the space are outside the nickname pattern, so no real user can register it.
        const val WITHDRAWN_NICKNAME = "(탈퇴한 사용자)"

        fun of(user: User): UserDisplay {
            // Not User.isActive(): that is the auth check; display has its own rule even if they match today.
            if (user.status != UserStatus.NORMAL) {
                return UserDisplay(nickname = WITHDRAWN_NICKNAME, hasProfileImage = false, isWithdrawn = true)
            }
            return UserDisplay(nickname = user.nickname, hasProfileImage = user.hasProfileImage, isWithdrawn = false)
        }
    }
}
