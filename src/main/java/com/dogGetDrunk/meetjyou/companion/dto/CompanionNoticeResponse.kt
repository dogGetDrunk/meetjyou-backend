package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.post.Post
import java.time.Instant
import java.util.UUID

data class CompanionNoticeResponse(
    val postUuid: UUID,
    val content: String?,
    /** When the content last changed; null without a notice. */
    val noticeUpdatedAt: Instant?,
) {
    companion object {
        fun of(post: Post, companionPlan: CompanionPlan) =
            CompanionNoticeResponse(
                postUuid = post.uuid,
                content = companionPlan.notice,
                noticeUpdatedAt = companionPlan.noticeUpdatedAt,
            )
    }
}
