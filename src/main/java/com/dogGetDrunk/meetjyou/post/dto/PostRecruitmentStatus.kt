package com.dogGetDrunk.meetjyou.post.dto

import com.dogGetDrunk.meetjyou.post.PostStatus

/**
 * What `postStatus` carries in post responses: a completed companion reads as closed. An app that knows
 * only these two values would fail on a third one, so [PostStatus] itself goes out under `status`.
 */
enum class PostRecruitmentStatus {
    RECRUITING,
    RECRUITMENT_COMPLETED,
    ;

    companion object {
        fun of(status: PostStatus): PostRecruitmentStatus = when (status) {
            PostStatus.RECRUITING -> RECRUITING
            PostStatus.RECRUITMENT_COMPLETED, PostStatus.COMPLETED -> RECRUITMENT_COMPLETED
        }
    }
}
