package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.post.Post
import java.util.UUID

data class JoinCompanionResponse(
    val postUuid: UUID,
    val status: String,
) {
    companion object {
        fun of(post: Post) = JoinCompanionResponse(postUuid = post.uuid, status = JoinRequestStatus.PENDING.name)
    }
}
