package com.dogGetDrunk.meetjyou.party.plan

import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyMemberAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.party.PartyRepository
import com.dogGetDrunk.meetjyou.party.dto.PartyNoticeResponse
import com.dogGetDrunk.meetjyou.party.dto.UpdatePartyNoticeRequest
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * The notice of a party's own plan. Only JOINED members read it, never a viewer of a plan-public post,
 * which is why it has its own route instead of riding on the plan response. No notification on change.
 */
@Service
class PartyPlanNoticeService(
    private val writeLock: PartyPlanWriteLock,
    private val partyRepository: PartyRepository,
    private val partyPlanReader: PartyPlanReader,
    private val userPartyRepository: UserPartyRepository,
    private val currentUserProvider: CurrentUserProvider,
) {
    private val log = LoggerFactory.getLogger(PartyPlanNoticeService::class.java)

    /** Same order as the party plan read: party, then plan (404), then access (403). Completed parties too. */
    @Transactional(readOnly = true)
    fun getNotice(partyUuid: UUID): PartyNoticeResponse {
        val party = partyRepository.findByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val partyPlan = partyPlanReader.find(partyUuid)
            ?: throw PlanNotFoundException(partyUuid, "Party $partyUuid has no plan")
        requireJoinedMember(partyUuid)
        return PartyNoticeResponse.of(party, partyPlan)
    }

    /**
     * Current host only; null, empty or blank clears it. Written under the party plan write lock (party row,
     * then plan row), the same lock completeParty and the plan unlink take, so it never lands on a
     * completed party or on a copy that is being replaced.
     */
    @Transactional
    fun updateNotice(partyUuid: UUID, request: UpdatePartyNoticeRequest): PartyNoticeResponse {
        val (party, partyPlan) = writeLock.acquire(partyUuid)
        partyPlan.notice = request.content?.takeIf { it.isNotBlank() }
        log.info(
            "Party plan notice updated. partyUuid={}, partyPlanUuid={}, length={}",
            partyUuid,
            partyPlan.uuid,
            partyPlan.notice?.length ?: 0,
        )
        return PartyNoticeResponse.of(party, partyPlan)
    }

    private fun requireJoinedMember(partyUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
        if (membership?.isActiveMember() != true) {
            throw PartyMemberAccessDeniedException(partyUuid, userUuid)
        }
    }
}
