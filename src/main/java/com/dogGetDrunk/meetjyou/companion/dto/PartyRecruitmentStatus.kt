package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.post.PostStatus

/** Recruitment status as the old party responses name it. The state itself is the post's [PostStatus]. */
enum class PartyRecruitmentStatus {
    OPEN,
    CLOSED,
    ;

    companion object {
        fun of(status: PostStatus): PartyRecruitmentStatus = when (status) {
            PostStatus.RECRUITING -> OPEN
            PostStatus.RECRUITMENT_COMPLETED, PostStatus.COMPLETED -> CLOSED
        }
    }
}
