package com.dogGetDrunk.meetjyou.user.dto

import com.dogGetDrunk.meetjyou.user.User
import java.time.Instant
import java.util.UUID

/** Tokens in account-number order: the i-th entry belongs to synthetic account i. */
data class LoadTestTokenBatchResponse(
    val accounts: List<LoadTestAccountToken>,
    val expiresAt: Instant,
) {
    companion object {
        fun of(accounts: List<LoadTestAccountToken>, expiresAt: Instant) =
            LoadTestTokenBatchResponse(accounts, expiresAt)
    }
}

data class LoadTestAccountToken(
    val userUuid: UUID,
    val accessToken: String,
) {
    companion object {
        fun of(user: User, accessToken: String) = LoadTestAccountToken(user.uuid, accessToken)
    }
}
