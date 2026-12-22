package com.dogGetDrunk.meetjyou.companion.plan

import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyMemberAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.dto.CompanionNoticeResponse
import com.dogGetDrunk.meetjyou.companion.dto.PartyNoticeResponse
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyNoticeRequest
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

/**
 * The notice of a party's own plan. Only JOINED members read it, never a viewer of a plan-public post,
 * which is why it has its own route instead of riding on the plan response. No notification on change.
 */
@Service
class CompanionPlanNoticeService(
    private val writeLock: CompanionPlanWriteLock,
    private val postRepository: PostRepository,
    private val companionPlanReader: CompanionPlanReader,
    private val companionMemberRepository: CompanionMemberRepository,
    private val currentUserProvider: CurrentUserProvider,
) {
    private val log = LoggerFactory.getLogger(CompanionPlanNoticeService::class.java)

    /** Same order as the party plan read: party, then plan (404), then access (403). Completed parties too. */
    @Transactional(readOnly = true)
    fun getNotice(partyUuid: UUID): PartyNoticeResponse {
        val (post, companionPlan) = readAsMember(partyUuid)
        return PartyNoticeResponse.of(post, companionPlan)
    }

    /** [getNotice] for the post routes. */
    @Transactional(readOnly = true)
    fun getCompanionNotice(partyUuid: UUID): CompanionNoticeResponse {
        val (post, companionPlan) = readAsMember(partyUuid)
        return CompanionNoticeResponse.of(post, companionPlan)
    }

    private fun readAsMember(partyUuid: UUID): Pair<Post, CompanionPlan> {
        val post = postRepository.findByLegacyPartyUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val companionPlan = companionPlanReader.find(partyUuid)
            ?: throw PlanNotFoundException(partyUuid, "Party $partyUuid has no plan")
        requireJoinedMember(partyUuid)
        return post to companionPlan
    }

    /**
     * Current host only; null, empty or blank clears it. Written under the party plan write lock (post row,
     * then plan row), the same lock completeParty and the plan unlink take, so it never lands on a
     * completed party or on a copy that is being replaced.
     */
    @Transactional
    fun updateNotice(partyUuid: UUID, request: UpdatePartyNoticeRequest): PartyNoticeResponse {
        val (post, companionPlan) = writeAsHost(partyUuid, request)
        return PartyNoticeResponse.of(post, companionPlan)
    }

    /** [updateNotice] for the post routes. */
    @Transactional
    fun updateCompanionNotice(partyUuid: UUID, request: UpdatePartyNoticeRequest): CompanionNoticeResponse {
        val (post, companionPlan) = writeAsHost(partyUuid, request)
        return CompanionNoticeResponse.of(post, companionPlan)
    }

    private fun writeAsHost(partyUuid: UUID, request: UpdatePartyNoticeRequest): Pair<Post, CompanionPlan> {
        val (post, companionPlan) = writeLock.acquire(partyUuid)
        companionPlan.changeNotice(request.content, Instant.now())
        log.info(
            "Party plan notice updated. partyUuid={}, companionPlanUuid={}, length={}",
            partyUuid,
            companionPlan.uuid,
            companionPlan.notice?.length ?: 0,
        )
        return post to companionPlan
    }

    private fun requireJoinedMember(partyUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        val membership = companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, userUuid)
        if (membership?.isActiveMember() != true) {
            throw PartyMemberAccessDeniedException(partyUuid, userUuid)
        }
    }
}
