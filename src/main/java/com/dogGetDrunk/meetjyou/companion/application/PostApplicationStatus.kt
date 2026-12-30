package com.dogGetDrunk.meetjyou.companion.application

import com.dogGetDrunk.meetjyou.companion.member.MemberStatus

/**
 * A viewer's standing in a party as post responses show it (`myApplicationStatus`). The values are the
 * ones the single membership row used to give, so the JSON strings stay the same: the membership's
 * state once there is one, otherwise the latest application's.
 */
enum class PostApplicationStatus {
    PENDING,
    JOINED,
    REJECTED,
    LEFT,
    BANNED,
    ;

    companion object {
        /** Null when the viewer neither is a member nor has an open or rejected application. */
        fun of(memberStatus: MemberStatus?, latestApplication: ApplicationStatus?): PostApplicationStatus? =
            when (memberStatus) {
                MemberStatus.JOINED -> JOINED
                MemberStatus.LEFT -> LEFT
                MemberStatus.BANNED -> BANNED
                null -> when (latestApplication) {
                    ApplicationStatus.PENDING -> PENDING
                    ApplicationStatus.REJECTED -> REJECTED
                    ApplicationStatus.ACCEPTED, ApplicationStatus.CANCELLED, null -> null
                }
            }
    }
}
