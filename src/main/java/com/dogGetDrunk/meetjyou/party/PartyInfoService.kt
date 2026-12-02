package com.dogGetDrunk.meetjyou.party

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
import com.dogGetDrunk.meetjyou.party.dto.CreatePartyRequest
import com.dogGetDrunk.meetjyou.party.dto.CreatePartyResponse
import com.dogGetDrunk.meetjyou.party.dto.PartyInfoLimits
import com.dogGetDrunk.meetjyou.party.dto.UpdatePartyInfoRequest
import com.dogGetDrunk.meetjyou.party.dto.UpdatePartyResponse
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.place.TravelDestinationResolver
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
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
// the plan ownership check and the host lookup. Same suppression as UserAuthService/TermsService.
@Suppress("LongParameterList", "TooManyFunctions")
class PartyInfoService(
    private val partyRepository: PartyRepository,
    private val postRepository: PostRepository,
    private val planRepository: PlanRepository,
    private val userPartyRepository: UserPartyRepository,
    private val userRepository: UserRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val currentUserProvider: CurrentUserProvider,
    private val idempotencyKeyService: IdempotencyKeyService,
    private val travelDestinationResolver: TravelDestinationResolver,
    private val regionCatalog: RegionCatalog,
) {
    private val log = LoggerFactory.getLogger(PartyInfoService::class.java)

    @Transactional
    fun createParty(request: CreatePartyRequest, idempotencyKey: String? = null): CreatePartyResponse {
        idempotencyKeyService.validateKeyLength(idempotencyKey)
        val host = requireCurrentUser()
        val requestHash = idempotencyKey?.let { idempotencyKeyService.hashRequest(request) }
        if (idempotencyKey != null && requestHash != null) {
            idempotencyKeyService.resolveExisting(IdempotencyScope.CREATE_PARTY, host, idempotencyKey, requestHash)
                ?.let { return buildCreatePartyResponse(it) }
        }

        val party = buildParty(request, host)
        partyRepository.save(party)
        userPartyRepository.save(UserParty(party, host, PartyRole.HOST))
        val chatRoom = chatRoomRepository.save(ChatRoom(party = party))

        if (idempotencyKey != null && requestHash != null) {
            idempotencyKeyService.record(IdempotencyScope.CREATE_PARTY, host, idempotencyKey, party.uuid, requestHash)
        }
        log.info("Party created: uuid={}, host={}, roomUuid={}", party.uuid, host.uuid, chatRoom.uuid)
        return CreatePartyResponse.of(party, regionCatalog.response(party.regionCode), chatRoom)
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
        validateWritable(party)
        validateItinStart(party, request.itinStart)
        validateCapacity(party, request.capacity)
        val plan = resolvePlanChange(party, request.planUuid, userUuid)
        val destination = travelDestinationResolver.resolve(
            request.regionCode, request.placeId, request.tourContentId, party.travelDestination(),
        )

        party.applyInfo(request.capacity, request.itinStart, request.itinFinish, request.location, destination)
        if (party.plan?.uuid != plan?.uuid) {
            party.plan = plan
            syncPostPlan(party, plan)
        }
        log.info("Party info updated: uuid={}", partyUuid)
        return UpdatePartyResponse.of(party, regionCatalog.response(party.regionCode))
    }

    private fun buildParty(request: CreatePartyRequest, host: User): Party {
        val destination = travelDestinationResolver.resolve(request.regionCode, request.placeId, request.tourContentId)
        val plan = request.planUuid?.let { findOwnedPlan(it, host.uuid) }
        val party = Party(
            itinStart = request.itinStart,
            itinFinish = request.itinFinish,
            destination = request.location,
            joined = 1,
            capacity = request.capacity,
            name = request.name,
        )
        party.plan = plan
        party.applyTravelDestination(destination)
        return party
    }

    private fun buildCreatePartyResponse(partyUuid: UUID): CreatePartyResponse {
        val party = partyRepository.findByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val chatRoom = chatRoomRepository.findByParty_Uuid(partyUuid)
            ?: throw ChatRoomNotFoundException(partyUuid.toString())
        return CreatePartyResponse.of(party, regionCatalog.response(party.regionCode), chatRoom)
    }

    private fun validateCurrentHost(partyUuid: UUID, userUuid: UUID) {
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
        if (membership?.isCurrentHost() != true) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
    }

    private fun validateWritable(party: Party) {
        if (party.progressStatus == PartyProgressStatus.COMPLETED) {
            throw InvalidInputException(value = party.uuid.toString(), message = "Completed party is read-only.")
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

    // Re-sending the stored plan skips the owner check, so a host who does not own the plan (e.g.
    // after delegation) can still edit the other fields. A different plan must be the caller's own:
    // a public post would otherwise expose someone else's plan.
    private fun resolvePlanChange(party: Party, planUuid: UUID?, userUuid: UUID): Plan? = when {
        planUuid == null -> null
        party.plan?.uuid == planUuid -> party.plan
        else -> findOwnedPlan(planUuid, userUuid)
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
    private fun syncPostPlan(party: Party, plan: Plan?) {
        val postUuid = postRepository.findUuidByPartyUuid(party.uuid) ?: return
        val post = postRepository.lockByUuid(postUuid) ?: return
        post.followPartyPlan(plan, null)
        log.info("Post plan synced with party. postUuid={}, planUuid={}", postUuid, plan?.uuid)
    }

    private fun requireCurrentUser(): User {
        val uuid = currentUserProvider.uuid
        return userRepository.findByUuid(uuid) ?: throw UserNotFoundException(uuid)
    }
}
