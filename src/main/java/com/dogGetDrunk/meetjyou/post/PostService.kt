package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PostNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PreferenceNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.UserNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyPostAlreadyExistsException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.post.PostUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyService
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyScope
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.chat.room.dto.ChatRoomResponse
import com.dogGetDrunk.meetjyou.image.cleanup.DeletedImageOwnersEvent
import com.dogGetDrunk.meetjyou.party.Party
import com.dogGetDrunk.meetjyou.party.PartyProgressStatus
import com.dogGetDrunk.meetjyou.party.PartyRepository
import com.dogGetDrunk.meetjyou.party.PartyService
import com.dogGetDrunk.meetjyou.place.RegionCatalog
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
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.partyapplication.PostApplicationStatus
import com.dogGetDrunk.meetjyou.userparty.MemberStatus
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationEventPublisher
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageImpl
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
    private val partyRepository: PartyRepository,
    private val planRepository: PlanRepository,
    private val markerRepository: MarkerRepository,
    private val userPartyRepository: UserPartyRepository,
    private val postViewService: PostViewService,
    private val currentUserProvider: CurrentUserProvider,
    private val chatRoomRepository: ChatRoomRepository,
    private val idempotencyKeyService: IdempotencyKeyService,
    private val regionCatalog: RegionCatalog,
) {
    private val log = LoggerFactory.getLogger(PostService::class.java)

    // Setter injection keeps the constructor stable for unit tests that build this class by hand;
    // there the default runs the block without a transaction. The setter is required, so the
    // application fails to start rather than silently reading without a transaction.
    @set:Autowired
    internal var postReadTransaction: PostReadTransaction = PostReadTransaction()

    // Same setter injection, for the same reason; the default drops events, which only hand-built
    // unit tests rely on.
    @set:Autowired
    internal var eventPublisher: ApplicationEventPublisher = ApplicationEventPublisher { }

    @Transactional
    fun createPost(request: CreatePostRequest, idempotencyKey: String? = null): CreatePostResponse {
        idempotencyKeyService.validateKeyLength(idempotencyKey)
        val host = requireCurrentUser()
        // Party row locked first, the order every post writer uses, and before the key lookup: a
        // same-key retry that waited on this lock then finds the winner's key row instead of failing
        // the one-post-per-party check. Where the read still sees an older snapshot (MySQL REPEATABLE
        // READ), the unique indexes decide and the controller's resolveAfterConflict answers.
        val party = partyRepository.lockByUuid(request.partyUuid) ?: throw PartyNotFoundException(request.partyUuid)
        val requestHash = idempotencyKey?.let { idempotencyKeyService.hashRequest(request) }
        if (idempotencyKey != null && requestHash != null) {
            idempotencyKeyService.resolveExisting(IdempotencyScope.CREATE_POST, host, idempotencyKey, requestHash)
                ?.let { return buildCreatePostResponse(it, host) }
        }
        validatePostCreatable(party, host.uuid)
        val post = buildPost(host, party, request)
        postRepository.save(post)
        if (request.companionSpec != null) saveCompPreference(post, request.companionSpec)

        if (idempotencyKey != null && requestHash != null) {
            idempotencyKeyService.record(IdempotencyScope.CREATE_POST, host, idempotencyKey, post.uuid, requestHash)
        }
        log.info("New post created: uuid={}, partyUuid={}", post.uuid, party.uuid)
        return CreatePostResponse.of(
            post, host, regionCatalog.response(party.regionCode), request.companionSpec, requireChatRoom(party),
        )
    }

    /**
     * Recovery path for the concurrent-double-submit race: two requests carrying the same
     * Idempotency-Key both pass createPost's pre-check (neither has committed yet), both enter
     * creation, and the loser's insert fails on a unique constraint (the idempotency key, or
     * uk_post_party since both target one party), rolling back its whole transaction.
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
        return buildCreatePostResponse(resourceUuid, author)
    }

    // A replayed create answers the requester's own create: the current host when there is one (it may
    // have changed since), otherwise the requester, since the create response always names a host.
    private fun buildCreatePostResponse(postUuid: UUID, requester: User): CreatePostResponse {
        val post = postRepository.findByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        val companionSpec = compPreferenceRepository.findAllByPost(post).toCompanionSpec()
        val region = regionCatalog.response(post.party.regionCode)
        val host = findCurrentHost(post) ?: requester
        return CreatePostResponse.of(post, host, region, companionSpec, requireChatRoom(post.party))
    }

    private fun requireChatRoom(party: Party): ChatRoomResponse {
        val chatRoom = chatRoomRepository.findByParty_Uuid(party.uuid)
            ?: throw ChatRoomNotFoundException(party.uuid.toString())
        return ChatRoomResponse.of(chatRoom)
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

    // Posts of the parties the user currently hosts: a post belongs to its party, not its writer.
    @Transactional(readOnly = true)
    fun getPostsByHostUuid(hostUuid: UUID, pageable: Pageable): Page<GetPostResponse> {
        if (!userRepository.existsByUuid(hostUuid)) throw UserNotFoundException(hostUuid)

        val posts = postRepository.findAllByHost(hostUuid, PartyRole.HOST, MemberStatus.JOINED, pageable)
        if (posts.content.isEmpty()) return posts.map { buildGetPostResponse(it, 0L) }

        val ctx = loadPostContextMaps(posts.content, currentUserProvider.uuid)
        return posts.map { buildGetPostResponse(it, ctx) }
    }

    // Guards the post image writes (upload PAR, delete) the controller runs outside a transaction.
    // No row lock, like PartyService.assertCurrentUserIsHost: a completion committing between this
    // check and the OCI call can let that one request through.
    @Transactional(readOnly = true)
    fun assertCurrentUserIsPostHost(postUuid: UUID) {
        val post = postRepository.findByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        validateCurrentHost(post, currentUserProvider.uuid)
        post.party.requireNotCompleted()
    }

    @Transactional(readOnly = true)
    fun getAllPosts(pageable: Pageable): Page<GetPostResponse> {
        val posts = resolvePostPage(findPostPageIds(pageable))
        if (posts.content.isEmpty()) return posts.map { buildGetPostResponse(it, 0L) }

        val ctx = loadPostContextMaps(posts.content, currentUserProvider.uuid)
        return posts.map { buildGetPostResponse(it, ctx) }
    }

    @Transactional
    fun updatePost(postUuid: UUID, request: UpdatePostRequest): UpdatePostResponse {
        // Party row first, then the post row: the same order as completeParty, updatePostStatus,
        // updatePartyInfo and deletePlan, so these writers queue on the party row instead of
        // deadlocking. The locked reads make the completed-party check below current.
        partyService.lockPartyOfPost(postUuid)
        val post = postRepository.lockByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        val host = requireCurrentUser()
        validateCurrentHost(post, host.uuid)
        post.party.requireNotCompleted()

        post.title = request.title
        post.content = request.content
        post.isInstant = request.isInstant
        post.followPartyPlan(post.party.plan, request.isPlanPublic)

        if (request.companionSpec != null) {
            // delete-then-insert instead of update — consider optimizing to an upsert
            compPreferenceRepository.deleteAllByPost(post)
            saveCompPreference(post, request.companionSpec)
        }

        log.info("Post updated: ${post.uuid}")
        return UpdatePostResponse.of(post, host, regionCatalog.response(post.party.regionCode), request.companionSpec)
    }

    @Transactional
    fun updatePostStatus(postUuid: UUID, request: UpdatePostStatusRequest): UpdatePostStatusResponse {
        // Party row locked before the post or party is loaded: completeParty writes this same
        // `status` column under that lock, so a stale "not completed" read would let a completed
        // party's post go back to RECRUITING. Lock order party -> post matches completeParty.
        partyService.lockPartyOfPost(postUuid)
        val post = postRepository.lockByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        validateCurrentHost(post, currentUserProvider.uuid)
        post.party.requireNotCompleted()

        post.status = request.status
        syncPartyRecruitment(post.party, request.status)
        log.info("Post status updated: uuid={} status={}", postUuid, request.status)
        return UpdatePostStatusResponse.of(post)
    }

    @Transactional
    fun deletePost(postUuid: UUID) {
        // Same party -> post locks as updatePost: completeParty writes the post under the party
        // lock, so an unlocked "not completed" read could delete a completed party's post.
        partyService.lockPartyOfPost(postUuid)
        val post = postRepository.lockByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        validateCurrentHost(post, currentUserProvider.uuid)

        post.party.requireNotCompleted()
        compPreferenceRepository.deleteAllByPost(post)
        postRepository.delete(post)
        eventPublisher.publishEvent(DeletedImageOwnersEvent(partyUuids = emptySet(), postUuids = setOf(postUuid)))
        log.info("Post deleted: uuid=$postUuid")
    }

    // Post writes follow the party's current host (UserParty.isCurrentHost), never the writer.
    private fun validateCurrentHost(post: Post, userUuid: UUID) {
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(post.party.uuid, userUuid)
        if (membership?.isCurrentHost() != true) {
            throw PostUpdateAccessDeniedException(post.uuid, userUuid)
        }
    }

    private fun validatePostCreatable(party: Party, userUuid: UUID) {
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(party.uuid, userUuid)
        if (membership?.isCurrentHost() != true) {
            throw PartyUpdateAccessDeniedException(party.uuid, userUuid)
        }
        party.requireNotCompleted()
        if (postRepository.findUuidByPartyUuid(party.uuid) != null) {
            throw PartyPostAlreadyExistsException(party.uuid)
        }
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
        val myStatusMap: Map<UUID, PostApplicationStatus>,
        val viewCountMap: Map<Long, Long>,
        val hostMap: Map<UUID, User>,
        val viewerUuid: UUID,
    )

    private fun loadPostContextMaps(posts: List<Post>, currentUserUuid: UUID): PostContextMaps {
        val planUuids = posts.mapNotNull { if (it.isPlanPublic == true) it.plan?.uuid else null }
        val partyUuids = posts.map { it.party.uuid }
        return PostContextMaps(
            compPrefsMap = compPreferenceRepository.findAllByPostIn(posts).groupBy { it.post.id },
            markersMap = if (planUuids.isEmpty()) emptyMap()
                else markerRepository.findAllByPlan_UuidIn(planUuids).groupBy { it.plan.uuid },
            myStatusMap = partyService.viewerApplicationStatuses(partyUuids, currentUserUuid),
            viewCountMap = postViewService.getViewCounts(posts.map { it.id }),
            hostMap = findCurrentHosts(partyUuids),
            viewerUuid = currentUserUuid,
        )
    }

    private fun findPostPageIds(pageable: Pageable): Page<Long> =
        if (pageable.sort.any { it.property.contains(PROPERTY_PATH_SEPARATOR) }) {
            postRepository.findPageIdsSortedByAssociation(pageable)
        } else {
            postRepository.findPageIds(pageable)
        }

    // Both reads share this read-only transaction's snapshot and every post has a party (NOT NULL FK, the
    // fetch's only inner join), so an id of the page always comes back; a missing one is a defect, not a
    // row to skip.
    private fun resolvePostPage(ids: Page<Long>): Page<Post> {
        if (ids.content.isEmpty()) return PageImpl(emptyList(), ids.pageable, ids.totalElements)
        val byId = postRepository.findAllWithAuthorByIdIn(ids.content).associateBy { it.id }
        val posts = ids.content.map { id -> byId[id] ?: error("post $id of the page not loaded") }
        return PageImpl(posts, ids.pageable, ids.totalElements)
    }

    private fun findCurrentHosts(partyUuids: List<UUID>): Map<UUID, User> =
        userPartyRepository
            .findAllWithUserByPartyUuidInAndRoleAndMemberStatus(partyUuids, PartyRole.HOST, MemberStatus.JOINED)
            .associate { it.party.uuid to it.user }

    // Null when the party has no current host: a completed party's host may leave, and the role row
    // then stays HOST with status LEFT. The post has no representative of its own to show instead.
    private fun findCurrentHost(post: Post): User? = findCurrentHosts(listOf(post.party.uuid))[post.party.uuid]

    private fun buildGetPostResponse(post: Post, views: Long): GetPostResponse {
        val companionSpec = compPreferenceRepository.findAllByPost(post).toCompanionSpec()
        val plan = resolvePlanView(post, currentUserProvider.uuid) { resolvePlanResponse(it.uuid) }
        val myApplicationStatus = partyService
            .viewerApplicationStatuses(listOf(post.party.uuid), currentUserProvider.uuid)[post.party.uuid]
        val region = regionCatalog.response(post.party.regionCode)
        val host = findCurrentHost(post)
        return GetPostResponse.of(post, host, region, companionSpec, views, plan, myApplicationStatus)
    }

    private fun buildGetPostResponse(post: Post, ctx: PostContextMaps): GetPostResponse {
        val companionSpec = (ctx.compPrefsMap[post.id] ?: emptyList()).toCompanionSpec()
        val plan = resolvePlanView(post, ctx.viewerUuid) { resolvePlanResponse(it, ctx.markersMap) }
        val myApplicationStatus = ctx.myStatusMap[post.party.uuid]
        val views = ctx.viewCountMap[post.id] ?: 0L
        val region = regionCatalog.response(post.party.regionCode)
        val host = ctx.hostMap[post.party.uuid]
        return GetPostResponse.of(post, host, region, companionSpec, views, plan, myApplicationStatus)
    }

    /**
     * A public plan as this viewer may see it: the owner gets it whole, anyone else the post's party's
     * itinerary with day 1 = the party's first day ([PlanPartyWindow]), an empty plan when they share no
     * day. A COMPLETED party shows its completion snapshot, not edits made afterwards.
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

    // The plan is the party's; the post records its writer and whether that plan is shown.
    private fun buildPost(author: User, party: Party, request: CreatePostRequest): Post {
        val post = Post(
            party = party,
            isInstant = request.isInstant,
            title = request.title,
            content = request.content,
        )
        post.author = author
        post.followPartyPlan(party.plan, request.isPlanPublic)
        return post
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

    private companion object {
        // Sort.Order property "plan.title": a path through an association, not a post column.
        const val PROPERTY_PATH_SEPARATOR = '.'
    }
}
