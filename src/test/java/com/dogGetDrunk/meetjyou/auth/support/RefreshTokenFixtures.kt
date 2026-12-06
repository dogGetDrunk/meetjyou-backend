package com.dogGetDrunk.meetjyou.auth.support

import com.dogGetDrunk.meetjyou.auth.refreshtoken.RefreshToken
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID

object RefreshTokenFixtures {
    // Named defaults let each case set only the state it is about.
    @Suppress("LongParameterList")
    fun refreshToken(
        user: User = UserFixtures.user(),
        jti: String = UUID.randomUUID().toString(),
        expiresAt: LocalDateTime = LocalDateTime.now().plusDays(30),
        // null = a token issued before session ids existed (legacy revocation paths)
        sessionId: UUID? = UUID.randomUUID(),
        revoked: Boolean = false,
        revokedAt: Instant? = null,
        replacedByJti: String? = null,
    ): RefreshToken {
        val token = RefreshToken(jti = jti, user = user, expiresAt = expiresAt, sessionId = sessionId)
        token.revoked = revoked
        token.revokedAt = revokedAt
        token.replacedByJti = replacedByJti
        return token
    }
}
