package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PostNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PreferenceNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.UserNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCapacityBelowJoinedException
import com.dogGetDrunk.meetjyou.common.exception.business.plan.PlanUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.post.PostUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyService
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyScope
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.chat.room.dto.ChatRoomResponse
import com.dogGetDrunk.meetjyou.party.Party
import com.dogGetDrunk.meetjyou.party.PartyService
import com.dogGetDrunk.meetjyou.party.dto.CreatePartyRequest
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.place.TravelDestination
import com.dogGetDrunk.meetjyou.place.TravelDestinationResolver
import com.dogGetDrunk.meetjyou.plan.Marker
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.post.dto.CompanionSpec
import com.dogGetDrunk.meetjyou.post.dto.CreatePostRequest
import com.dogGetDrunk.meetjyou.post.dto.CreatePostResponse
import com.dogGetDrunk.meetjyou.post.dto.GetPostResponse
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostRequest
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostResponse
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostStatusRequest
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostStatusResponse
import com.dogGetDrunk.meetjyou.post.view.PostViewService
import com.dogGetDrunk.meetjyou.preference.CompPreference
import com.dogGetDrunk.meetjyou.preference.CompPreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.toCompanionSpec
import com.dogGetDrunk.meetjyou.party.PartyProgressStatus
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class PostService(
    private val postRepository: PostRepository,
    private val userRepository: UserRepository,
    private val compPreferenceRepository: CompPreferenceRepository,
    private val preferenceRepository: PreferenceRepository,
    private val partyService: PartyService,
    private val planRepository: PlanRepository,
    private val markerRepository: MarkerRepository,
    private val userPartyRepository: UserPartyRepository,
    private val postViewService: PostViewService,
    private val currentUserProvider: CurrentUserProvider,
    private val chatRoomRepository: ChatRoomRepository,
    private val idempotencyKeyService: IdempotencyKeyService,
    private val travelDestinationResolver: TravelDestinationResolver,
    private val regionCatalog: RegionCatalog,
) {
    private val log = LoggerFactory.getLogger(PostService::class.java)

    // Setter injection keeps the constructor stable for unit tests that build this class by hand;
    // there the default runs the block without a transaction. The setter is required, so the
    // application fails to start rather than silently reading without a transaction.
    @set:Autowired
    internal var postReadTransaction: PostReadTransaction = PostReadTransaction()

    @Transactional
    fun createPost(request: CreatePostRequest, idempotencyKey: String? = null): CreatePostResponse {
        idempotencyKeyService.validateKeyLength(idempotencyKey)
        val author = requireCurrentUser()

        if (idempotencyKey != null) {
            val requestHash = idempotencyKeyService.hashRequest(request)
            idempotencyKeyService.resolveExisting(IdempotencyScope.CREATE_POST, author, idempotencyKey, requestHash)
                ?.let { return buildCreatePostResponse(it) }
        }

        val destination = travelDestinationResolver.resolve(request.regionCode, request.placeId, request.tourContentId)
        val planRef = resolvePlanReference(request.planUuid, request.isPlanPublic)
        val partyResult = partyService.createParty(buildCreatePartyRequest(request, author.uuid, destination))
        val post = buildPost(author, partyResult.party, request, planRef)
        post.applyTravelDestination(destination)
        postRepository.save(post)
        if (request.companionSpec != null) saveCompPreference(post, request.companionSpec)

        if (idempotencyKey != null) {
            val requestHash = idempotencyKeyService.hashRequest(request)
            idempotencyKeyService.record(IdempotencyScope.CREATE_POST, author, idempotencyKey, post.uuid, requestHash)
        }

        log.info("New post created: $post")
        val region = regionCatalog.response(post.regionCode)
        return CreatePostResponse.of(post, region, request.companionSpec, ChatRoomResponse.of(partyResult.chatRoom))
    }

    /**
     * Recovery path for the concurrent-double-submit race: two requests carrying the same
     * Idempotency-Key both pass createPost's pre-check (neither has committed yet), both enter
     * creation, and the loser's idempotencyKeyService.record() insert fails on the unique
     * constraint, rolling back its whole transaction (Post/Party/ChatRoom/CompPreference).
     * PostController catches that constraint violation and calls this instead of a bare
     * re-fetch-by-key - a bare re-fetch would hand the loser the winner's resource even if the two
     * requests carried different bodies, silently defeating the hash check. Re-running
     * resolveExisting here re-validates the hash, so a genuine same-body double-tap resolves to
     * the winner's resource while a same-key-different-body collision still 409s.
     * Returns null when no key row exists: the violation came from something other than the
     * idempotency race, so the controller rethrows the original exception (409/500 as mapped).
     */
    @Transactional(readOnly = true)
    fun resolveAfterConflict(request: CreatePostRequest, idempotencyKey: String): CreatePostResponse? {
        val author = requireCurrentUser()
        val requestHash = idempotencyKeyService.hashRequest(request)
        val resourceUuid = idempotencyKeyService
            .resolveExisting(IdempotencyScope.CREATE_POST, author, idempotencyKey, requestHash)
            ?: return null
        return buildCreatePostResponse(resourceUuid)
    }

    private fun buildCreatePostResponse(postUuid: UUID): CreatePostResponse {
        val post = postRepository.findByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        val companionSpec = compPreferenceRepository.findAllByPost(post).toCompanionSpec()
        val chatRoom = chatRoomRepository.findByParty_Uuid(post.party.uuid) ?: throw PostNotFoundException(postUuid)
        val region = regionCatalog.response(post.regionCode)
        return CreatePostResponse.of(post, region, companionSpec, ChatRoomResponse.of(chatRoom))
    }

    // No transaction here on purpose: the read-only transaction ends (and returns its connection)
    // before the view-count write opens its own, so one pooled connection is enough for both.
    // The response keeps the view count from before this view.
    fun getPostByUuid(postUuid: UUID): GetPostResponse {
        val detail = postReadTransaction.run { readPostDetail(postUuid) }
        if (detail.viewerId != null) {
            runCatching { postViewService.incrementIfEligible(detail.postId, detail.viewerId) }
                .onFailure { log.warn("Failed to increment view count. postId={}", detail.postId, it) }
        }
        return detail.response
    }

    private fun readPostDetail(postUuid: UUID): PostDetail {
        val post = postRepository.findByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        val views = postViewService.getViewCount(post.id)
        val response = buildGetPostResponse(post, views)
        val viewer = userRepository.findByUuid(currentUserProvider.uuid)
        return PostDetail(response, post.id, viewer?.id)
    }

    private data class PostDetail(val response: GetPostResponse, val postId: Long, val viewerId: Long?)

    @Transactional(readOnly = true)
    fun getPostByAuthorUuid(authorUuid: UUID, pageable: Pageable): Page<GetPostResponse> {
        if (!userRepository.existsByUuid(authorUuid)) throw UserNotFoundException(authorUuid)

        val posts = postRepository.findAllByAuthorUuidWithAuthor(authorUuid, pageable)
        if (posts.content.isEmpty()) return posts.map { buildGetPostResponse(it, 0L) }

        val ctx = loadPostContextMaps(posts.content, currentUserProvider.uuid)
        return posts.map { buildGetPostResponse(it, ctx) }
    }

    @Transactional(readOnly = true)
    fun verifyPostAuthor(postUuid: UUID, userUuid: UUID): Boolean {
        return postRepository.existsByUuidAndAuthor_Uuid(postUuid, userUuid)
    }

    @Transactional(readOnly = true)
    fun assertCurrentUserIsAuthor(postUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        if (!verifyPostAuthor(postUuid, userUuid)) {
            throw PostUpdateAccessDeniedException(postUuid, userUuid)
        }
    }

    @Transactional(readOnly = true)
    fun getAllPosts(pageable: Pageable): Page<GetPostResponse> {
        val posts = postRepository.findAllWithAuthor(pageable)
        if (posts.content.isEmpty()) return posts.map { buildGetPostResponse(it, 0L) }

        val ctx = loadPostContextMaps(posts.content, currentUserProvider.uuid)
        return posts.map { buildGetPostResponse(it, ctx) }
    }

    @Transactional
    fun updatePost(postUuid: UUID, request: UpdatePostRequest): UpdatePostResponse {
        // Party row first, then the post row: the same order as completeParty, updatePostStatus
        // and deletePlan, so these writers queue on the party row instead of deadlocking. Both
        // locked reads return the latest committed rows, so `joined` below is current.
        partyService.lockPartyOfPost(postUuid)
        val post = postRepository.lockByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        assertIsAuthor(post, postUuid, currentUserProvider.uuid)
        validatePostWritable(postUuid, post)
        validateCapacityNotBelowJoined(post.party, request.capacity)

        val destination =
            travelDestinationResolver.resolve(
                request.regionCode, request.placeId, request.tourContentId, post.travelDestination(),
            )

        applyPlanChange(post, request.planUuid, request.isPlanPublic)
        applyPostFields(post, request)
        post.applyTravelDestination(destination)
        post.party.syncFromPost(
            request.capacity, request.itinStart, request.itinFinish, request.location, destination,
        )

        if (request.companionSpec != null) {
            // delete-then-insert instead of update — consider optimizing to an upsert
            compPreferenceRepository.deleteAllByPost(post)
            saveCompPreference(post, request.companionSpec)
        }

        log.info("Post updated: ${post.uuid}")
        return UpdatePostResponse.of(post, regionCatalog.response(post.regionCode), request.companionSpec)
    }

    @Transactional
    fun updatePostStatus(postUuid: UUID, request: UpdatePostStatusRequest): UpdatePostStatusResponse {
        // Party row locked before the post or party is loaded: completeParty writes this same
        // `status` column under that lock, so a stale "not completed" read would let a completed
        // party's post go back to RECRUITING. Lock order party -> post matches completeParty.
        partyService.lockPartyOfPost(postUuid)
        val post = postRepository.lockByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        val userUuid = currentUserProvider.uuid
        assertIsAuthor(post, postUuid, userUuid)
        validatePostWritable(postUuid, post)

        post.status = request.status
        syncPartyRecruitment(post.party, request.status)
        log.info("Post status updated: uuid={} status={}", postUuid, request.status)
        return UpdatePostStatusResponse.of(post)
    }

    @Transactional
    fun deletePost(postUuid: UUID) {
        val post = postRepository.findByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        val userUuid = currentUserProvider.uuid
        assertIsAuthor(post, postUuid, userUuid)

        validatePostWritable(postUuid, post)
        compPreferenceRepository.deleteAllByPost(post)
        postRepository.delete(post)
        log.info("Post deleted: uuid=$postUuid")
    }

    private fun assertIsAuthor(post: Post, postUuid: UUID, userUuid: UUID) {
        if (userUuid != post.author.uuid) {
            throw PostUpdateAccessDeniedException(postUuid, post.author.uuid, userUuid)
        }
    }

    private fun validateCapacityNotBelowJoined(party: Party, capacity: Int) {
        if (capacity < party.joined) {
            throw PartyCapacityBelowJoinedException(party.uuid, capacity, party.joined)
        }
    }

    private fun applyPostFields(post: Post, request: UpdatePostRequest) {
        post.title = request.title
        post.content = request.content
        post.isInstant = request.isInstant
        post.itinStart = request.itinStart
        post.itinFinish = request.itinFinish
        post.location = request.location
        post.capacity = request.capacity
    }

    private fun syncPartyRecruitment(party: Party, status: PostStatus) {
        when (status) {
            PostStatus.RECRUITMENT_COMPLETED -> party.closeRecruitment()
            PostStatus.RECRUITING -> party.openRecruitment()
        }
    }

    private fun requireCurrentUser(): User {
        val uuid = currentUserProvider.uuid
        return userRepository.findByUuid(uuid) ?: throw UserNotFoundException(uuid)
    }

    private data class PostContextMaps(
        val compPrefsMap: Map<Long, List<CompPreference>>,
        val markersMap: Map<UUID, List<Marker>>,
        val myStatusMap: Map<UUID, UserParty>,
        val viewCountMap: Map<Long, Long>,
        val viewerUuid: UUID,
    )

    private fun loadPostContextMaps(posts: List<Post>, currentUserUuid: UUID): PostContextMaps {
        val planUuids = posts.mapNotNull { if (it.isPlanPublic == true) it.plan?.uuid else null }
        val partyUuids = posts.map { it.party.uuid }
        return PostContextMaps(
            compPrefsMap = compPreferenceRepository.findAllByPostIn(posts).groupBy { it.post.id },
            markersMap = if (planUuids.isEmpty()) emptyMap()
                else markerRepository.findAllByPlan_UuidIn(planUuids).groupBy { it.plan.uuid },
            myStatusMap = userPartyRepository.findAllByParty_UuidInAndUser_Uuid(partyUuids, currentUserUuid)
                .associateBy { it.party.uuid },
            viewCountMap = postViewService.getViewCounts(posts.map { it.id }),
            viewerUuid = currentUserUuid,
        )
    }

    private fun buildGetPostResponse(post: Post, views: Long): GetPostResponse {
        val companionSpec = compPreferenceRepository.findAllByPost(post).toCompanionSpec()
        val plan = resolvePlanView(post, currentUserProvider.uuid) { resolvePlanResponse(it.uuid) }
        val myApplicationStatus = userPartyRepository
            .findByParty_UuidAndUser_Uuid(post.party.uuid, currentUserProvider.uuid)
            ?.memberStatus
        val region = regionCatalog.response(post.regionCode)
        return GetPostResponse.of(post, region, companionSpec, views, plan, myApplicationStatus)
    }

    private fun buildGetPostResponse(post: Post, ctx: PostContextMaps): GetPostResponse {
        val companionSpec = (ctx.compPrefsMap[post.id] ?: emptyList()).toCompanionSpec()
        val plan = resolvePlanView(post, ctx.viewerUuid) { resolvePlanResponse(it, ctx.markersMap) }
        val myApplicationStatus = ctx.myStatusMap[post.party.uuid]?.memberStatus
        val views = ctx.viewCountMap[post.id] ?: 0L
        val region = regionCatalog.response(post.regionCode)
        return GetPostResponse.of(post, region, companionSpec, views, plan, myApplicationStatus)
    }

    /**
     * A public plan as this viewer may see it: the owner gets it whole, anyone else only the days it shares
     * with the post's party. A COMPLETED party shows its completion snapshot, not edits made afterwards.
     */
    private fun resolvePlanView(post: Post, viewerUuid: UUID, live: (Plan) -> GetPlanResponse?): GetPlanResponse? {
        if (post.isPlanPublic != true) return null
        val party = post.party
        return resolvePlanBase(post, live)
            ?.let { PlanPartyWindow.forViewer(it, viewerUuid, party.itinStart, party.itinFinish) }
    }

    private fun resolvePlanBase(post: Post, live: (Plan) -> GetPlanResponse?): GetPlanResponse? =
        if (post.party.progressStatus == PartyProgressStatus.COMPLETED) {
            partyService.readPlanSnapshot(post.party)
        } else {
            post.plan?.let(live)
        }

    private fun resolvePlanResponse(planUuid: UUID): GetPlanResponse? {
        val markers = markerRepository.findAllByPlan_UuidOrderByDayNumAscIdxAsc(planUuid)
        val plan = planRepository.findByUuid(planUuid) ?: return null
        return GetPlanResponse.of(plan, markers, regionCatalog.response(plan.regionCode))
    }

    private fun resolvePlanResponse(plan: Plan, markersMap: Map<UUID, List<Marker>>): GetPlanResponse {
        return GetPlanResponse.of(plan, markersMap[plan.uuid] ?: emptyList(), regionCatalog.response(plan.regionCode))
    }

    private fun resolvePlanReference(planUuid: UUID?, isPlanPublic: Boolean?): Pair<Plan, Boolean>? {
        if (planUuid == null) return null
        val plan = planRepository.findByUuid(planUuid) ?: throw PlanNotFoundException(planUuid)
        // Ownership guard: a post may only reference a plan owned by the author. Without this,
        // attaching someone else's private plan with isPlanPublic=true would expose it (both
        // embedded in the post response and readable through the post's party plan endpoint).
        val currentUserUuid = currentUserProvider.uuid
        if (plan.owner.uuid != currentUserUuid) {
            throw PlanUpdateAccessDeniedException(planUuid, currentUserUuid)
        }
        val public = isPlanPublic
            ?: throw InvalidInputException(value = "isPlanPublic", message = "isPlanPublic is required when planUuid is provided")
        return Pair(plan, public)
    }

    private fun applyPlanChange(post: Post, planUuid: UUID?, isPlanPublic: Boolean?) {
        val planRef = resolvePlanReference(planUuid, isPlanPublic)
        post.plan = planRef?.first
        post.isPlanPublic = planRef?.second
        post.party.plan = planRef?.first
        log.info("Post plan synced with party. postUuid=${post.uuid}, planUuid=${planRef?.first?.uuid}")
    }

    private fun validatePostWritable(postUuid: UUID, post: Post) {
        if (post.party?.progressStatus == PartyProgressStatus.COMPLETED) {
            throw InvalidInputException(
                value = postUuid.toString(),
                message = "Post linked to a completed party is read-only.",
            )
        }
    }

    private fun buildCreatePartyRequest(
        request: CreatePostRequest,
        ownerUuid: UUID,
        destination: TravelDestination,
    ) = CreatePartyRequest(
        itinStart = request.itinStart,
        itinFinish = request.itinFinish,
        destination = request.location,
        capacity = request.capacity,
        joined = 1,
        name = request.title,
        planUuid = request.planUuid,
        ownerUuid = ownerUuid,
        travelDestination = destination,
    )

    private fun buildPost(author: User, party: Party, request: CreatePostRequest, planRef: Pair<Plan, Boolean>?): Post =
        Post(
            party = party,
            isInstant = request.isInstant,
            title = request.title,
            content = request.content,
            itinStart = request.itinStart,
            itinFinish = request.itinFinish,
            location = request.location,
            capacity = request.capacity,
        ).apply {
            this.author = author
            if (planRef != null) {
                this.plan = planRef.first
                this.isPlanPublic = planRef.second
            }
        }

    private fun saveCompPreference(post: Post, companionSpec: CompanionSpec?) {
        if (companionSpec == null) {
            log.debug("No companion preferences for postUuid: {}", post.uuid)
            return
        }

        val formalizedNames: Map<PreferenceType, List<String>> = companionSpec.formalizeTypesToNames()
        if (formalizedNames.isEmpty()) {
            log.debug("No valid companion preferences for postUuid: {}", post.uuid)
            return
        }

        val compPreferences: List<CompPreference> = buildList {
            formalizedNames.forEach { (type, names) ->
                val preferences = preferenceRepository.findAllByTypeAndNameIn(type, names)
                val foundNames = preferences.map { it.name }.toSet()
                val missing = names.toSet() - foundNames
                if (missing.isNotEmpty()) {
                    log.warn("Unknown preference names for type $type: $missing")
                    throw PreferenceNotFoundException(missing.joinToString(", "))
                }
                addAll(preferences.map { pref -> CompPreference(post, pref) })
            }
        }

        val deduped = compPreferences.distinctBy { it.preference.id }
        compPreferenceRepository.saveAll(deduped)
        log.debug("Saved {} companion preferences for postUuid: {}", deduped.size, post.uuid)
    }
}
