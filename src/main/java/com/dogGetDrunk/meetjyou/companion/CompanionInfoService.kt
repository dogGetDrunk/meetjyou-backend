package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.UserNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCapacityBelowJoinedException
import com.dogGetDrunk.meetjyou.common.exception.business.plan.PlanUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyService
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyScope
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.dto.CreatePartyRequest
import com.dogGetDrunk.meetjyou.companion.dto.CreatePartyResponse
import com.dogGetDrunk.meetjyou.companion.dto.PartyInfoLimits
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyInfoRequest
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyResponse
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.place.TravelDestinationResolver
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanLinker
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

/**
 * The party is the single source of capacity, itinerary, destination and plan. It is created on its
 * own (a post is optional and attached later) and those values change only here.
 */
@Service
// One entry point for the party's own fields (create and info update): splitting it would duplicate
// the source plan ownership check and the host lookup. Same suppression as UserAuthService/TermsService.
@Suppress("LongParameterList", "TooManyFunctions")
class CompanionInfoService(
    private val partyRepository: PartyRepository,
    private val postRepository: PostRepository,
    private val planRepository: PlanRepository,
    private val companionPlanReader: CompanionPlanReader,
    private val companionPlanLinker: CompanionPlanLinker,
    private val companionMemberRepository: CompanionMemberRepository,
    private val userRepository: UserRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val currentUserProvider: CurrentUserProvider,
    private val idempotencyKeyService: IdempotencyKeyService,
    private val travelDestinationResolver: TravelDestinationResolver,
    private val regionCatalog: RegionCatalog,
) {
    private val log = LoggerFactory.getLogger(CompanionInfoService::class.java)

    @Transactional
    fun createParty(request: CreatePartyRequest, idempotencyKey: String? = null): CreatePartyResponse {
        idempotencyKeyService.validateKeyLength(idempotencyKey)
        val host = requireCurrentUser()
        val requestHash = idempotencyKey?.let { idempotencyKeyService.hashRequest(request) }
        if (idempotencyKey != null && requestHash != null) {
            idempotencyKeyService.resolveExisting(IdempotencyScope.CREATE_PARTY, host, idempotencyKey, requestHash)
                ?.let { return buildCreatePartyResponse(it) }
        }

        // Checked before anything is written: only the caller's own personal plan can be copied in.
        val source = request.planUuid?.let { findOwnedPlan(it, host.uuid) }
        val party = buildParty(request)
        partyRepository.save(party)
        val companionPlan = source?.let { companionPlanLinker.copyInto(party, it) }
        companionMemberRepository.save(CompanionMember(party, host, CompanionRole.HOST))
        val chatRoom = chatRoomRepository.save(ChatRoom(party = party))

        if (idempotencyKey != null && requestHash != null) {
            idempotencyKeyService.record(IdempotencyScope.CREATE_PARTY, host, idempotencyKey, party.uuid, requestHash)
        }
        log.info("Party created: uuid={}, host={}, roomUuid={}", party.uuid, host.uuid, chatRoom.uuid)
        return CreatePartyResponse.of(party, regionCatalog.response(party.regionCode), chatRoom, companionPlan?.uuid)
    }

    /**
     * Same recovery as PostService.resolveAfterConflict: the loser of a same-key double submit
     * re-checks the request hash instead of looking the winner up by key alone. Null when no key row
     * exists, so the controller rethrows the original violation.
     */
    @Transactional(readOnly = true)
    fun resolveAfterConflict(request: CreatePartyRequest, idempotencyKey: String): CreatePartyResponse? {
        val host = requireCurrentUser()
        val requestHash = idempotencyKeyService.hashRequest(request)
        val partyUuid = idempotencyKeyService
            .resolveExisting(IdempotencyScope.CREATE_PARTY, host, idempotencyKey, requestHash)
            ?: return null
        return buildCreatePartyResponse(partyUuid)
    }

    @Transactional
    fun updatePartyInfo(partyUuid: UUID, request: UpdatePartyInfoRequest): UpdatePartyResponse {
        // Locked refresh first: capacity is checked against the committed `joined` (approve/ban/leave
        // write it under this lock), and a stale "not completed" read can't pass the writable check.
        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val userUuid = currentUserProvider.uuid
        validateCurrentHost(partyUuid, userUuid)
        party.requireNotCompleted()
        validateItinStart(party, request.itinStart)
        validateCapacity(party, request.capacity)
        val currentPlan = companionPlanReader.find(partyUuid)
        val planChange = resolvePlanChange(currentPlan, request.planUuid, userUuid)
        val destination = travelDestinationResolver.resolve(
            request.regionCode, request.placeId, request.tourContentId, party.travelDestination(),
        )

        party.applyInfo(request.capacity, request.itinStart, request.itinFinish, request.location, destination)
        // After applyInfo: a new copy is cut to the party's new itinerary.
        val companionPlan = applyPlanChange(party, currentPlan, planChange)
        log.info("Party info updated: uuid={}", partyUuid)
        return UpdatePartyResponse.of(party, regionCatalog.response(party.regionCode), companionPlan?.uuid)
    }

    private fun buildParty(request: CreatePartyRequest): Party {
        val destination = travelDestinationResolver.resolve(request.regionCode, request.placeId, request.tourContentId)
        val party = Party(
            itinStart = request.itinStart,
            itinFinish = request.itinFinish,
            destination = request.location,
            joined = 1,
            capacity = request.capacity,
            name = request.name,
        )
        party.applyTravelDestination(destination)
        return party
    }

    private fun buildCreatePartyResponse(partyUuid: UUID): CreatePartyResponse {
        val party = partyRepository.findByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val chatRoom = chatRoomRepository.findByParty_Uuid(partyUuid)
            ?: throw ChatRoomNotFoundException(partyUuid.toString())
        val planUuid = companionPlanReader.find(partyUuid)?.uuid
        return CreatePartyResponse.of(party, regionCatalog.response(party.regionCode), chatRoom, planUuid)
    }

    private fun validateCurrentHost(partyUuid: UUID, userUuid: UUID) {
        val membership = companionMemberRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
        if (membership?.isCurrentHost() != true) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
    }

    // Only a changed start must not be in the past: re-sending the stored start keeps an already
    // started trip editable.
    private fun validateItinStart(party: Party, itinStart: Instant) {
        if (itinStart != party.itinStart && PartyInfoLimits.isStartInPast(itinStart)) {
            throw InvalidInputException(value = itinStart.toString(), message = "itinStart must not be in the past.")
        }
    }

    private fun validateCapacity(party: Party, capacity: Int) {
        if (capacity < party.joined) {
            throw PartyCapacityBelowJoinedException(party.uuid, capacity, party.joined)
        }
    }

    private sealed interface PlanChange {
        data object Keep : PlanChange
        data object Remove : PlanChange
        class CopyFrom(val source: Plan) : PlanChange
    }

    // Re-sending the party's plan uuid keeps it, so any current host (also after a hand-over) can edit
    // the other fields. Anything else to link must be the caller's own personal plan: it is copied, and
    // a public post would otherwise expose someone else's plan.
    private fun resolvePlanChange(current: CompanionPlan?, planUuid: UUID?, userUuid: UUID): PlanChange = when {
        planUuid == null -> if (current == null) PlanChange.Keep else PlanChange.Remove
        current?.uuid == planUuid -> PlanChange.Keep
        else -> PlanChange.CopyFrom(findOwnedPlan(planUuid, userUuid))
    }

    // The party row is locked. The old copy goes before the new one is saved (one plan per party).
    private fun applyPlanChange(party: Party, current: CompanionPlan?, change: PlanChange): CompanionPlan? =
        when (change) {
            PlanChange.Keep -> current
            PlanChange.Remove -> {
                current?.let { companionPlanLinker.remove(it) }
                syncPostPlan(party, partyHasPlan = false)
                null
            }
            is PlanChange.CopyFrom -> {
                current?.let { companionPlanLinker.remove(it) }
                val copy = companionPlanLinker.copyInto(party, change.source)
                syncPostPlan(party, partyHasPlan = true)
                copy
            }
        }

    private fun findOwnedPlan(planUuid: UUID, userUuid: UUID): Plan {
        val plan = planRepository.findByUuid(planUuid) ?: throw PlanNotFoundException(planUuid)
        if (plan.owner.uuid != userUuid) {
            throw PlanUpdateAccessDeniedException(planUuid, userUuid)
        }
        return plan
    }

    // Party row is already locked; the post row is locked second (party -> post, the order every
    // post writer uses) and re-read fresh before its plan link follows the party's.
    private fun syncPostPlan(party: Party, partyHasPlan: Boolean) {
        val postUuid = postRepository.findUuidByPartyUuid(party.uuid) ?: return
        val post = postRepository.lockByUuid(postUuid) ?: return
        post.followCompanionPlan(partyHasPlan, null)
        log.info("Post plan visibility synced with party. postUuid={}, partyHasPlan={}", postUuid, partyHasPlan)
    }

    private fun requireCurrentUser(): User {
        val uuid = currentUserProvider.uuid
        return userRepository.findByUuid(uuid) ?: throw UserNotFoundException(uuid)
    }
}
