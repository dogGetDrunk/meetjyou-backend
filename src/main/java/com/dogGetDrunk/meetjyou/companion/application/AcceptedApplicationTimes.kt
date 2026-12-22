package com.dogGetDrunk.meetjyou.companion.application

import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import java.time.Instant

/**
 * Application time of each membership's accepted application, keyed by (post id, user id), in one query. A
 * membership without one (the host, who never applied) is missing; callers show its own joinedAt instead.
 */
fun CompanionApplicationRepository.acceptedApplicationTimes(
    memberships: List<CompanionMember>,
): Map<Pair<Long, Long>, Instant> {
    if (memberships.isEmpty()) return emptyMap()
    return findAllByPostIdInAndApplicantIdInAndStatus(
        memberships.map { it.post.id }.toSet(),
        memberships.map { it.user.id }.toSet(),
        ApplicationStatus.ACCEPTED,
    ).associate { (it.post.id to it.applicant.id) to it.appliedAt }
}
