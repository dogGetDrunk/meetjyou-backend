package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.UserNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.plan.PlanReadAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.plan.PlanUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyService
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyScope
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.party.PartyProgressStatus
import com.dogGetDrunk.meetjyou.party.PartyRepository
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.place.TravelDestinationResolver
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.plan.dto.CreatePlanRequest
import com.dogGetDrunk.meetjyou.plan.dto.CreatePlanResponse
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.plan.dto.PlanSummaryResponse
import com.dogGetDrunk.meetjyou.plan.dto.UpdatePlanRequest
import com.dogGetDrunk.meetjyou.plan.dto.UpdatePlanResponse
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostStatus
import com.dogGetDrunk.meetjyou.user.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class PlanService(
    private val planRepository: PlanRepository,
    private val markerRepository: MarkerRepository,
    private val userRepository: UserRepository,
    private val postRepository: PostRepository,
    private val partyRepository: PartyRepository,
    private val currentUserProvider: CurrentUserProvider,
    private val idempotencyKeyService: IdempotencyKeyService,
    private val travelDestinationResolver: TravelDestinationResolver,
    private val regionCatalog: RegionCatalog,
) {
    private val log = LoggerFactory.getLogger(PlanService::class.java)

    @Transactional
    fun createPlan(request: CreatePlanRequest, idempotencyKey: String? = null): CreatePlanResponse {
        idempotencyKeyService.validateKeyLength(idempotencyKey)
        val user = currentUserProvider.user

        if (idempotencyKey != null) {
            val requestHash = idempotencyKeyService.hashRequest(request)
            idempotencyKeyService.resolveExisting(IdempotencyScope.CREATE_PLAN, user, idempotencyKey, requestHash)
                ?.let { return buildCreatePlanResponse(it) }
        }

        val destination = travelDestinationResolver.resolve(request.regionCode, request.placeId, request.tourContentId)
        val plan = Plan(
            title = request.title,
            itinStart = request.itinStart,
            itinFinish = request.itinFinish,
            destination = request.location,
            centerLat = request.centerLat,
            centerLng = request.centerLng,
            memo = request.memo,
            owner = user
        )
        plan.applyTravelDestination(destination)

        planRepository.save(plan)

        val markers = request.markers.map { req ->
            Marker(
                lat = req.lat,
                lng = req.lng,
                date = req.date,
                dayNum = req.dayNum,
                idx = req.idx,
                place = req.place,
                memo = req.memo,
                plan = plan,
            )
        }

        markerRepository.saveAll(markers)

        if (idempotencyKey != null) {
            val requestHash = idempotencyKeyService.hashRequest(request)
            idempotencyKeyService.record(IdempotencyScope.CREATE_PLAN, user, idempotencyKey, plan.uuid, requestHash)
        }

        log.info("New plan created: uuid=${plan.uuid} markers=${markers.size}")

        return CreatePlanResponse.of(plan, regionCatalog.response(plan.regionCode), markers)
    }

    /**
     * See PostService.resolveAfterConflict for why the controller's recovery path must re-run
     * resolveExisting (re-validating the request hash) rather than a bare re-fetch by key.
     * Returns null when no key row exists: the violation was not an idempotency race, so the
     * controller rethrows the original exception.
     */
    @Transactional(readOnly = true)
    fun resolveAfterConflict(request: CreatePlanRequest, idempotencyKey: String): CreatePlanResponse? {
        val user = currentUserProvider.user
        val requestHash = idempotencyKeyService.hashRequest(request)
        val resourceUuid = idempotencyKeyService
            .resolveExisting(IdempotencyScope.CREATE_PLAN, user, idempotencyKey, requestHash)
            ?: return null
        return buildCreatePlanResponse(resourceUuid)
    }

    private fun buildCreatePlanResponse(planUuid: UUID): CreatePlanResponse {
        val plan = planRepository.findByUuid(planUuid) ?: throw PlanNotFoundException(planUuid)
        val markers = markerRepository.findAllByPlan_UuidOrderByDayNumAscIdxAsc(planUuid)
        return CreatePlanResponse.of(plan, regionCatalog.response(plan.regionCode), markers)
    }

    @Transactional(readOnly = true)
    fun getPlanByUuid(planUuid: UUID): GetPlanResponse {
        val plan = planRepository.findByUuid(planUuid)
            ?: throw PlanNotFoundException(planUuid)

        // Owner only: everyone else sees a plan through a party, cut to its days (GET /parties/{uuid}/plan)
        val currentUserUuid = currentUserProvider.uuid
        if (plan.owner.uuid != currentUserUuid) {
            throw PlanReadAccessDeniedException(planUuid, currentUserUuid)
        }

        val markers = markerRepository.findAllByPlan_UuidOrderByDayNumAscIdxAsc(planUuid)
        return GetPlanResponse.of(plan, markers, regionCatalog.response(plan.regionCode))
    }

    @Transactional(readOnly = true)
    fun getPlansByUserUuid(userUuid: UUID, pageable: Pageable): Page<GetPlanResponse> {
        if (!userRepository.existsByUuid(userUuid)) {
            throw UserNotFoundException(userUuid)
        }

        val plans = planRepository.findAllByOwner_Uuid(userUuid, pageable)
        val markersByPlanUuid = resolveMarkersByPlan(plans.content.map { it.uuid })
        return plans.map {
            GetPlanResponse.of(it, markersByPlanUuid[it.uuid] ?: emptyList(), regionCatalog.response(it.regionCode))
        }
    }

    private fun resolveMarkersByPlan(planUuids: List<UUID>): Map<UUID, List<Marker>> {
        if (planUuids.isEmpty()) return emptyMap()
        return markerRepository.findAllByPlan_UuidInOrderByDayNumAscIdxAsc(planUuids)
            .groupBy { it.plan.uuid }
    }

    @Transactional(readOnly = true)
    fun getMyPlans(pageable: Pageable): Page<PlanSummaryResponse> {
        val plans = planRepository.findAllByOwner_Uuid(currentUserProvider.uuid, pageable)
        val statusByPlanUuid = resolveRecruitStatuses(plans.content.map { it.uuid })

        return plans.map { PlanSummaryResponse.of(it, statusByPlanUuid[it.uuid]) }
    }

    private fun resolveRecruitStatuses(planUuids: List<UUID>): Map<UUID, PlanRecruitStatus> {
        if (planUuids.isEmpty()) return emptyMap()
        return postRepository.findAllByPlan_UuidIn(planUuids)
            .mapNotNull { post -> post.plan?.let { it.uuid to post.toRecruitStatus() } }
            .toMap()
    }

    private fun Post.toRecruitStatus(): PlanRecruitStatus = when {
        status == PostStatus.RECRUITMENT_COMPLETED -> PlanRecruitStatus.RECRUITMENT_COMPLETED
        isInstant -> PlanRecruitStatus.INSTANT
        else -> PlanRecruitStatus.RECRUITING
    }

    @Transactional
    fun updatePlan(planUuid: UUID, request: UpdatePlanRequest): UpdatePlanResponse {
        val plan = planRepository.findByUuid(planUuid)
            ?: throw PlanNotFoundException(planUuid)
        val currentUserUuid = currentUserProvider.uuid

        if (plan.owner.uuid != currentUserUuid) {
            throw PlanUpdateAccessDeniedException(planUuid, currentUserUuid)
        }
        // Not `destination`: that name is the plan's free-text field inside the apply block below.
        val travelDestination =
            travelDestinationResolver.resolve(
                request.regionCode, request.placeId, request.tourContentId, plan.travelDestination(),
            )

        plan.apply {
            title = request.title
            itinStart = request.itinStart
            itinFinish = request.itinFinish
            destination = request.location
            centerLat = request.centerLat
            centerLng = request.centerLng
            memo = request.memo
            favorite = request.favorite
        }
        plan.applyTravelDestination(travelDestination)

        log.info("Plan updated: uuid=$planUuid")
        return UpdatePlanResponse.of(plan, regionCatalog.response(plan.regionCode))
    }

    @Transactional
    fun deletePlan(planUuid: UUID) {
        val plan = planRepository.findByUuid(planUuid)
            ?: throw PlanNotFoundException(planUuid)
        val currentUserUuid = currentUserProvider.uuid

        if (plan.owner.uuid != currentUserUuid) {
            throw PlanUpdateAccessDeniedException(planUuid, currentUserUuid)
        }

        // party.plan_id and post.plan_id reference plan without ON DELETE CASCADE, so linked rows
        // are detached first. Bulk UPDATEs match on the latest row, not this transaction's snapshot,
        // so a link switched to another plan meanwhile survives (#201). Party goes first: updatePost
        // locks the party row before the post row, so waiting on the party row keeps the same order.
        // An edit that switches plans can still deadlock here on the party plan_id index entry;
        // that rare overlap is accepted and surfaces as a 409 (see party rules).
        partyRepository.detachPlan(plan)
        postRepository.detachPlan(plan, PartyProgressStatus.COMPLETED)

        markerRepository.deleteAllByPlan(plan)
        planRepository.delete(plan)
        log.info("Plan deleted: uuid=$planUuid")
    }
}
