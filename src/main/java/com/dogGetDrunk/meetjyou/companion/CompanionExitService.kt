package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.common.exception.business.ConcurrentRequestConflictException
import com.dogGetDrunk.meetjyou.common.exception.business.party.InactiveMemberLeaveException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.User
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * Leaving parties: the leave API for one party and the account withdrawal for all of them go through
 * [CompanionExitProcessor]. Lock order post → membership → application → post; the withdrawal takes the
 * user's own applications before its memberships (see [exitAllParties]).
 */
@Service
class CompanionExitService(
    private val postRepository: PostRepository,
    private val companionMemberRepository: CompanionMemberRepository,
    private val companionApplicationRepository: CompanionApplicationRepository,
    private val processor: CompanionExitProcessor,
    private val events: CompanionExitEvents,
    private val currentUserProvider: CurrentUserProvider,
) {
    private val log = LoggerFactory.getLogger(CompanionExitService::class.java)

    @Transactional
    fun leaveParty(partyUuid: UUID) {
        val user = currentUserProvider.user
        log.info("Party leave requested. partyUuid={}, userUuid={}", partyUuid, user.uuid)

        val post = postRepository.lockByLegacyPartyUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val joined =
            companionMemberRepository.lockAllByPartyUuidInAndMemberStatus(listOf(partyUuid), MemberStatus.JOINED)
        if (joined.none { it.user.id == user.id }) {
            resolveNotJoined(partyUuid, user.uuid)
            return
        }
        val outcome = processor.exit(user, listOf(post), joined)
        events.finish(user, outcome, revokeChatAccess = true)
        log.info("Party leave completed. partyUuid={}, userUuid={}", partyUuid, user.uuid)
    }

    /**
     * Withdrawal (G6): leaves every party the user is JOINED in, completed ones included, and deletes
     * the user's pending applications, in the caller's transaction. Nothing comes back on a restore.
     * Lock order post → application → membership, the order approve uses (post → application →
     * membership insert): an approve of this user that got its locks first commits, and the membership
     * check below then answers 409 instead of the two deadlocking.
     */
    @Transactional
    fun exitAllParties(user: User) {
        // Plain scalar read, then the post lock as the first read of those parties. The locked
        // membership read below sees the latest rows; one in a party not locked here was approved
        // after this transaction's snapshot → 409, and the retry sees it.
        val parties = postRepository.lockAllByIdIn(
            companionMemberRepository.findPostIdsByUserIdAndMemberStatus(user.id, MemberStatus.JOINED)
        )
        val pendingIds =
            companionApplicationRepository.lockAllByApplicantIdAndStatus(user.id, ApplicationStatus.PENDING)
            .map { it.id }
        if (pendingIds.isNotEmpty()) companionApplicationRepository.deleteAllByIdIn(pendingIds)

        val mine = companionMemberRepository.lockAllByUserIdAndMemberStatusIn(user.id, listOf(MemberStatus.JOINED))
        val joinedPostIds = mine.map { it.post.id }.toSet()
        if (!parties.map { it.id }.toSet().containsAll(joinedPostIds)) {
            throw ConcurrentRequestConflictException(user.uuid.toString(), "Membership changed during withdrawal")
        }

        // A party whose membership left JOINED meanwhile (e.g. a ban) is no longer the user's to leave.
        val targets = parties.filter { it.id in joinedPostIds }
        val joined = companionMemberRepository.lockAllByPartyUuidInAndMemberStatus(
            targets.map { it.legacyPartyUuid },
            MemberStatus.JOINED,
        )
        events.finish(user, processor.exit(user, targets, joined), revokeChatAccess = false)
        log.info(
            "Parties left on withdrawal. userUuid={}, partyCount={}, cancelledRequests={}",
            user.uuid, targets.size, pendingIds.size,
        )
    }

    private fun resolveNotJoined(partyUuid: UUID, userUuid: UUID) {
        val membership = companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, userUuid)
            ?: rejectNonMemberLeave(partyUuid, userUuid)
        // A lost response can make the member resend a leave that already landed: same state, success.
        if (membership.memberStatus != MemberStatus.LEFT) throw InactiveMemberLeaveException(userUuid)
        log.info("Member already left; treating retry as success. partyUuid={}, userUuid={}", partyUuid, userUuid)
    }

    // An applicant (pending or rejected) is not a stranger to the party: 409, as when the application
    // was a membership row; a user with no relation to the post → 403.
    private fun rejectNonMemberLeave(partyUuid: UUID, userUuid: UUID): Nothing {
        companionApplicationRepository.findFirstByPostLegacyPartyUuidAndApplicantUuidOrderByIdDesc(partyUuid, userUuid)
            ?: throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        throw InactiveMemberLeaveException(userUuid)
    }
}
