package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.UserNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCapacityBelowJoinedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.plan.PlanUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyService
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyScope
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.dto.CreatePartyRequest
import com.dogGetDrunk.meetjyou.companion.dto.CreatePartyResponse
import com.dogGetDrunk.meetjyou.companion.dto.PartyInfoLimits
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyInfoRequest
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyResponse
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanLinker
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.place.TravelDestinationResolver
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

/**
 * Every write of a companion's capacity, itinerary, destination and plan, for the old party routes and
 * the post routes alike, so the two cannot drift: [createCompanion] and [applyInfo] are the shared steps.
 * The old route creates a hidden post that is published later; a post create makes a visible one at once.
 */
@Service
// One entry point for the party's own fields (create and info update): splitting it would duplicate
// the source plan ownership check and the host lookup. Same suppression as UserAuthService/TermsService.
@Suppress("LongParameterList", "TooManyFunctions")
class CompanionInfoService(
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

        val (post, chatRoom, companionPlan) = createCompanion(request.toInfo(), request.name, host)

        if (idempotencyKey != null && requestHash != null) {
            idempotencyKeyService.record(
                IdempotencyScope.CREATE_PARTY, host, idempotencyKey, post.legacyPartyUuid, requestHash,
            )
        }
        log.info("Party created: uuid={}, host={}, roomUuid={}", post.legacyPartyUuid, host.uuid, chatRoom.uuid)
        return CreatePartyResponse.of(post, regionCatalog.response(post.regionCode), chatRoom, companionPlan?.uuid)
    }

    data class CreatedCompanion(val post: Post, val chatRoom: ChatRoom, val companionPlan: CompanionPlan?)

    /**
     * The companion's rows in the caller's transaction: post, plan copy, HOST membership, chat room. The
     * post stays hidden unless [prepare], which runs before the first write, publishes it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    fun createCompanion(
        info: CompanionInfo,
        title: String,
        host: User,
        prepare: (Post) -> Unit = {},
    ): CreatedCompanion {
        // Checked before anything is written: only the caller's own personal plan can be copied in.
        val source = info.planUuid?.let { findOwnedPlan(it, host.uuid) }
        val post = buildPost(info, title, host)
        prepare(post)
        postRepository.save(post)
        val companionPlan = source?.let { companionPlanLinker.copyInto(post, it) }
        companionMemberRepository.save(CompanionMember(post, host, CompanionRole.HOST))
        val chatRoom = chatRoomRepository.save(ChatRoom(post = post))
        return CreatedCompanion(post, chatRoom, companionPlan)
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
        val post = postRepository.lockByLegacyPartyUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val userUuid = currentUserProvider.uuid
        validateCurrentHost(partyUuid, userUuid)
        post.requireNotCompleted()
        val companionPlan = applyInfo(post, request.toInfo(), userUuid)
        log.info("Party info updated: uuid={}", partyUuid)
        return UpdatePartyResponse.of(post, regionCatalog.response(post.regionCode), companionPlan?.uuid)
    }

    /**
     * Replaces the companion's info and returns its plan afterwards. The caller holds the post row lock and
     * has checked the current host and "not completed"; every check here runs before the first write.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    fun applyInfo(post: Post, info: CompanionInfo, userUuid: UUID): CompanionPlan? {
        validateItinStart(post, info.itinStart)
        validateCapacity(post, info.capacity)
        val currentPlan = companionPlanReader.find(post.legacyPartyUuid)
        val planChange = resolvePlanChange(currentPlan, info.planUuid, userUuid)
        val destination = travelDestinationResolver.resolve(
            info.regionCode, info.placeId, info.tourContentId, post.travelDestination(),
        )

        post.applyInfo(info.capacity, info.itinStart, info.itinFinish, info.location, destination)
        // After applyInfo: a new copy is cut to the companion's new itinerary.
        return applyPlanChange(post, currentPlan, planChange)
    }

    private fun buildPost(info: CompanionInfo, title: String, host: User): Post {
        val destination = travelDestinationResolver.resolve(info.regionCode, info.placeId, info.tourContentId)
        val post = Post(
            itinStart = info.itinStart,
            itinFinish = info.itinFinish,
            destination = info.location,
            joined = 1,
            capacity = info.capacity,
            title = title,
        )
        post.author = host
        post.applyTravelDestination(destination)
        return post
    }

    private fun buildCreatePartyResponse(partyUuid: UUID): CreatePartyResponse {
        val post = postRepository.findByLegacyPartyUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val chatRoom = chatRoomRepository.findByPostLegacyPartyUuid(partyUuid)
            ?: throw ChatRoomNotFoundException(partyUuid.toString())
        val planUuid = companionPlanReader.find(partyUuid)?.uuid
        return CreatePartyResponse.of(post, regionCatalog.response(post.regionCode), chatRoom, planUuid)
    }

    private fun validateCurrentHost(partyUuid: UUID, userUuid: UUID) {
        val membership = companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, userUuid)
        if (membership?.isCurrentHost() != true) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
    }

    // Only a changed start must not be in the past: re-sending the stored start keeps an already
    // started trip editable.
    private fun validateItinStart(post: Post, itinStart: Instant) {
        if (itinStart != post.itinStart && PartyInfoLimits.isStartInPast(itinStart)) {
            throw InvalidInputException(value = itinStart.toString(), message = "itinStart must not be in the past.")
        }
    }

    private fun validateCapacity(post: Post, capacity: Int) {
        if (capacity < post.joined) {
            throw PartyCapacityBelowJoinedException(post.legacyPartyUuid, capacity, post.joined)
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

    // The post row is locked. The old copy goes before the new one is saved (one plan per party).
    private fun applyPlanChange(post: Post, current: CompanionPlan?, change: PlanChange): CompanionPlan? =
        when (change) {
            PlanChange.Keep -> current
            PlanChange.Remove -> {
                current?.let { companionPlanLinker.remove(it) }
                post.followPlan(hasPlan = false, requestedPublic = null)
                null
            }
            is PlanChange.CopyFrom -> {
                current?.let { companionPlanLinker.remove(it) }
                val copy = companionPlanLinker.copyInto(post, change.source)
                post.followPlan(hasPlan = true, requestedPublic = null)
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

    private fun requireCurrentUser(): User {
        val uuid = currentUserProvider.uuid
        return userRepository.findByUuid(uuid) ?: throw UserNotFoundException(uuid)
    }
}
