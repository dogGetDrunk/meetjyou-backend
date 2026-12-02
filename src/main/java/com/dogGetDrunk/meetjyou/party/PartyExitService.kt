package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.common.exception.business.ConcurrentRequestConflictException
import com.dogGetDrunk.meetjyou.common.exception.business.party.InactiveMemberLeaveException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.userparty.MemberStatus
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * Leaving parties: the leave API for one party and the account withdrawal for all of them go through
 * [PartyExitProcessor]. Lock order party → membership → post, as approve and the post paths use.
 */
@Service
class PartyExitService(
    private val partyRepository: PartyRepository,
    private val userPartyRepository: UserPartyRepository,
    private val processor: PartyExitProcessor,
    private val events: PartyExitEvents,
    private val currentUserProvider: CurrentUserProvider,
) {
    private val log = LoggerFactory.getLogger(PartyExitService::class.java)

    @Transactional
    fun leaveParty(partyUuid: UUID) {
        val user = currentUserProvider.user
        log.info("Party leave requested. partyUuid={}, userUuid={}", partyUuid, user.uuid)

        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val joined = userPartyRepository.lockAllByPartyUuidInAndMemberStatus(listOf(partyUuid), MemberStatus.JOINED)
        if (joined.none { it.user.id == user.id }) {
            resolveNotJoined(partyUuid, user.uuid)
            return
        }
        val outcome = processor.exit(user, listOf(party), joined)
        events.finish(user, outcome, revokeChatAccess = true)
        log.info("Party leave completed. partyUuid={}, userUuid={}", partyUuid, user.uuid)
    }

    /**
     * Withdrawal (G6): leaves every party the user is JOINED in, completed ones included, and deletes
     * the user's pending requests, in the caller's transaction. Nothing comes back on a restore.
     */
    @Transactional
    fun exitAllParties(user: User) {
        // Plain scalar read, then the party lock as the first read of those parties. The locked
        // membership read below sees the latest rows; one in a party not locked here was approved
        // after this transaction's snapshot → 409, and the retry sees it.
        val parties = partyRepository.lockAllByIdIn(
            userPartyRepository.findPartyIdsByUserIdAndMemberStatus(user.id, MemberStatus.JOINED)
        )
        val mine = userPartyRepository.lockAllByUserIdAndMemberStatusIn(user.id, EXIT_STATUSES)
        val lockedIds = parties.map { it.id }.toSet()
        val joinedPartyIds = mine.filter { it.memberStatus == MemberStatus.JOINED }.map { it.party.id }.toSet()
        if (!lockedIds.containsAll(joinedPartyIds)) {
            throw ConcurrentRequestConflictException(user.uuid.toString(), "Membership changed during withdrawal")
        }
        val pendingIds = mine.filter { it.memberStatus == MemberStatus.PENDING }.map { it.id }
        if (pendingIds.isNotEmpty()) userPartyRepository.deleteAllByIdIn(pendingIds)

        // A party whose membership left JOINED meanwhile (e.g. a ban) is no longer the user's to leave.
        val targets = parties.filter { it.id in joinedPartyIds }
        val joined = userPartyRepository.lockAllByPartyUuidInAndMemberStatus(
            targets.map { it.uuid },
            MemberStatus.JOINED,
        )
        events.finish(user, processor.exit(user, targets, joined), revokeChatAccess = false)
        log.info(
            "Parties left on withdrawal. userUuid={}, partyCount={}, cancelledRequests={}",
            user.uuid, targets.size, pendingIds.size,
        )
    }

    private fun resolveNotJoined(partyUuid: UUID, userUuid: UUID) {
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
            ?: throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        // A lost response can make the member resend a leave that already landed: same state, success.
        if (membership.memberStatus != MemberStatus.LEFT) throw InactiveMemberLeaveException(userUuid)
        log.info("Member already left; treating retry as success. partyUuid={}, userUuid={}", partyUuid, userUuid)
    }

    private companion object {
        val EXIT_STATUSES = listOf(MemberStatus.JOINED, MemberStatus.PENDING)
    }
}
