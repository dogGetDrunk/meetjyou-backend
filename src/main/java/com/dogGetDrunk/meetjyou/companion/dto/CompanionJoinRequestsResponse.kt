package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import java.time.Instant
import java.util.UUID

data class CompanionJoinRequest(
    val userUuid: UUID,
    val nickname: String,
    val hasProfileImage: Boolean,
    val isWithdrawn: Boolean,
    val applicationNote: String?,
    val appliedAt: Instant,
) {
    companion object {
        fun of(application: CompanionApplication): CompanionJoinRequest {
            val applicant = UserDisplay.of(application.applicant)
            return CompanionJoinRequest(
                userUuid = application.applicant.uuid,
                nickname = applicant.nickname,
                hasProfileImage = applicant.hasProfileImage,
                isWithdrawn = applicant.isWithdrawn,
                applicationNote = application.note,
                appliedAt = application.appliedAt,
            )
        }
    }
}

data class CompanionJoinRequestsResponse(
    val postUuid: UUID,
    val requests: List<CompanionJoinRequest>,
) {
    companion object {
        fun of(post: Post, pending: List<CompanionApplication>) =
            CompanionJoinRequestsResponse(postUuid = post.uuid, requests = pending.map { CompanionJoinRequest.of(it) })
    }
}
