package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.companion.CompanionInfo
import com.dogGetDrunk.meetjyou.companion.CompanionInfoService
import com.dogGetDrunk.meetjyou.companion.LegacyPartySort
import com.dogGetDrunk.meetjyou.companion.dto.PartyInfoLimits
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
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
import com.dogGetDrunk.meetjyou.companion.CompanionService
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.post.dto.CompanionSpec
import com.dogGetDrunk.meetjyou.post.dto.CreatePostRequest
import com.dogGetDrunk.meetjyou.post.dto.CreatePostResponse
import com.dogGetDrunk.meetjyou.post.dto.GetPostResponse
import com.dogGetDrunk.meetjyou.post.dto.PostListFilter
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
import com.dogGetDrunk.meetjyou.companion.application.PostApplicationStatus
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Suppress("LongParameterList")
class PostService(
    private val postRepository: PostRepository,
    private val userRepository: UserRepository,
    private val compPreferenceRepository: CompPreferenceRepository,
    private val preferenceRepository: PreferenceRepository,
    private val companionService: CompanionService,
    private val companionPlanReader: CompanionPlanReader,
    private val companionMemberRepository: CompanionMemberRepository,
    private val postViewService: PostViewService,
    private val currentUserProvider: CurrentUserProvider,
    private val chatRoomRepository: ChatRoomRepository,
    private val idempotencyKeyService: IdempotencyKeyService,
    private val regionCatalog: RegionCatalog,
) {
    private val postListPages = PostListPages(postRepository, regionCatalog)
    private val log = LoggerFactory.getLogger(PostService::class.java)

    // Setter injection keeps the constructor stable for unit tests that build this class by hand;
    // there the default runs the block without a transaction. The setter is required, so the
    // application fails to start rather than silently reading without a transaction.
    @set:Autowired
    internal var postReadTransaction: PostReadTransaction = PostReadTransaction()

    // Same setter injection, for the same reason: only the paths that carry companion info use it.
    @set:Autowired
    internal lateinit var companionInfoService: CompanionInfoService

    @Transactional
    fun createPost(request: CreatePostRequest, idempotencyKey: String? = null): CreatePostResponse {
        idempotencyKeyService.validateKeyLength(idempotencyKey)
        val companion = request.companion
        if (companion != null) return createWithCompanion(request, companion.toInfo(), idempotencyKey)
        val partyUuid = request.partyUuid
            ?: throw InvalidInputException(value = "null", message = "Either partyUuid or companion is required.")
        return publishCompanion(partyUuid, request, idempotencyKey)
    }

    // The new app's create: post, companion, member and chat room in one request.
    private fun createWithCompanion(
        request: CreatePostRequest,
        info: CompanionInfo,
        idempotencyKey: String?,
    ): CreatePostResponse {
        val host = requireCurrentUser()
        val requestHash = idempotencyKey?.let { idempotencyKeyService.hashRequest(request) }
        findCreated(host, idempotencyKey, requestHash)?.let { return it }
        // After the replay: a retry stays a success even when the start has passed since.
        validateStart(info)
        val isPublic = resolveVisibility(request.isPublic, Post.PUBLIC_BY_DEFAULT, request.isPlanPublic)
        val (post, chatRoom, companionPlan) = companionInfoService.createCompanion(info, request.title, host) {
            it.publish(host, request.title, request.content, request.isInstant)
            it.isPublic = isPublic
        }
        post.followPlan(hasPlan = companionPlan != null, requestedPublic = request.isPlanPublic)
        if (request.companionSpec != null) saveCompPreference(post, request.companionSpec)
        recordCreated(host, idempotencyKey, requestHash, post)
        log.info("Post created with its companion: uuid={}, roomUuid={}", post.uuid, chatRoom.uuid)
        return CreatePostResponse.of(
            post, host, regionCatalog.response(post.regionCode), request.companionSpec, ChatRoomResponse.of(chatRoom),
            companionPlan?.uuid,
        )
    }

    private fun validateStart(info: CompanionInfo) {
        if (PartyInfoLimits.isStartInPast(info.itinStart)) {
            throw InvalidInputException(
                value = info.itinStart.toString(), message = "itinStart must not be in the past.",
            )
        }
    }

    // Refused rather than stored as private: the app would show a plan as public that nobody can read.
    private fun resolveVisibility(requested: Boolean?, stored: Boolean, planPublic: Boolean?): Boolean {
        val isPublic = requested ?: stored
        if (!isPublic && planPublic == true) {
            throw InvalidInputException(value = "true", message = "isPlanPublic must not be true on a private post.")
        }
        return isPublic
    }

    private fun findCreated(host: User, idempotencyKey: String?, requestHash: String?): CreatePostResponse? {
        if (idempotencyKey == null || requestHash == null) return null
        return idempotencyKeyService
            .resolveExisting(IdempotencyScope.CREATE_POST, host, idempotencyKey, requestHash)
            ?.let { buildCreatePostResponse(it, host) }
    }

    private fun recordCreated(host: User, idempotencyKey: String?, requestHash: String?, post: Post) {
        if (idempotencyKey == null || requestHash == null) return
        idempotencyKeyService.record(IdempotencyScope.CREATE_POST, host, idempotencyKey, post.uuid, requestHash)
    }

    // The old app's second step: makes the hidden post `POST /parties` created visible.
    private fun publishCompanion(
        partyUuid: UUID,
        request: CreatePostRequest,
        idempotencyKey: String?,
    ): CreatePostResponse {
        // The transaction's first read, and a locking one: the REPEATABLE READ snapshot of every plain read
        // below starts after the lock, so a same-key retry that waited here finds the winner's key row
        // instead of failing the one-post-per-companion check.
        val post = postRepository.lockByLegacyPartyUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val host = requireCurrentUser()
        val requestHash = idempotencyKey?.let { idempotencyKeyService.hashRequest(request) }
        findCreated(host, idempotencyKey, requestHash)?.let { return it }
        validatePublishable(post, host.uuid)
        val isPublic = resolveVisibility(request.isPublic, post.isPublic, request.isPlanPublic)
        val companionPlan = companionPlanReader.find(post.legacyPartyUuid)
        post.publish(host, request.title, request.content, request.isInstant)
        post.isPublic = isPublic
        post.followPlan(hasPlan = companionPlan != null, requestedPublic = request.isPlanPublic)
        if (request.companionSpec != null) saveCompPreference(post, request.companionSpec)

        recordCreated(host, idempotencyKey, requestHash, post)
        log.info("Post published: uuid={}, partyUuid={}", post.uuid, post.legacyPartyUuid)
        return CreatePostResponse.of(
            post, host, regionCatalog.response(post.regionCode), request.companionSpec, requireChatRoom(post),
            companionPlan?.uuid,
        )
    }

    /**
     * Recovery path for the concurrent-double-submit race: two requests carrying the same
     * Idempotency-Key both pass createPost's pre-check (neither has committed yet), both enter
     * creation, and the loser's insert fails on the idempotency key's unique constraint, rolling
     * back its whole transaction. Two creates for one party queue on the post row instead.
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
        val post = postRepository.findVisibleByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        val companionSpec = compPreferenceRepository.findAllByPost(post).toCompanionSpec()
        val region = regionCatalog.response(post.regionCode)
        val host = findCurrentHost(post) ?: requester
        val planUuid = companionPlanReader.find(post.legacyPartyUuid)?.uuid
        return CreatePostResponse.of(post, host, region, companionSpec, requireChatRoom(post), planUuid)
    }

    private fun requireChatRoom(post: Post): ChatRoomResponse {
        val chatRoom = chatRoomRepository.findByPostLegacyPartyUuid(post.legacyPartyUuid)
            ?: throw ChatRoomNotFoundException(post.legacyPartyUuid.toString())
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
        val post = postRepository.findVisibleByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        val views = postViewService.getViewCount(post.id)
        val response = buildGetPostResponse(post, views)
        val viewer = userRepository.findByUuid(currentUserProvider.uuid)
        return PostDetail(response, post.id, viewer?.id)
    }

    private data class PostDetail(val response: GetPostResponse, val postId: Long, val viewerId: Long?)

    // Posts the user currently hosts: a post belongs to its companion, not its writer. The host also finds
    // the private ones.
    @Transactional(readOnly = true)
    fun getPostsByHostUuid(hostUuid: UUID, pageable: Pageable): Page<GetPostResponse> {
        if (!userRepository.existsByUuid(hostUuid)) throw UserNotFoundException(hostUuid)

        val posts = postRepository.findAllByHost(
            hostUuid, CompanionRole.HOST, MemberStatus.JOINED,
            includePrivate = hostUuid == currentUserProvider.uuid,
            pageable = LegacyPartySort.ofPostList(pageable),
        )
        if (posts.content.isEmpty()) return posts.map { buildGetPostResponse(it, 0L) }

        val ctx = loadPostContextMaps(posts.content, currentUserProvider.uuid)
        return posts.map { buildGetPostResponse(it, ctx) }
    }

    // Guards the post image writes (upload PAR, delete) the controller runs outside a transaction.
    // No row lock, like CompanionService.assertCurrentUserIsHost: a completion committing between this
    // check and the OCI call can let that one request through.
    @Transactional(readOnly = true)
    fun assertCurrentUserIsPostHost(postUuid: UUID) {
        val post = postRepository.findVisibleByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        validateCurrentHost(post, currentUserProvider.uuid)
        post.requireNotCompleted()
    }

    @Transactional(readOnly = true)
    fun getAllPosts(pageable: Pageable, filter: PostListFilter = PostListFilter()): Page<GetPostResponse> {
        val posts = postListPages.find(pageable, filter)
        if (posts.content.isEmpty()) return posts.map { buildGetPostResponse(it, 0L) }

        val ctx = loadPostContextMaps(posts.content, currentUserProvider.uuid)
        return posts.map { buildGetPostResponse(it, ctx) }
    }

    @Transactional
    fun updatePost(postUuid: UUID, request: UpdatePostRequest): UpdatePostResponse {
        // The post row is the companion's root lock: every writer takes it first, so they queue here instead
        // of deadlocking. The locked read makes the completed check below current.
        val post = postRepository.lockVisibleByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        val host = requireCurrentUser()
        validateCurrentHost(post, host.uuid)
        post.requireNotCompleted()
        val isPublic = resolveVisibility(request.isPublic, post.isPublic, request.isPlanPublic)
        // The plan copy is created and removed only under the post row lock held above.
        val companionPlan = when (val companion = request.companion) {
            null -> companionPlanReader.find(post.legacyPartyUuid)
            else -> companionInfoService.applyInfo(post, companion.toInfo(), host.uuid)
        }

        post.title = request.title
        post.content = request.content
        post.isInstant = request.isInstant
        post.isPublic = isPublic
        post.followPlan(hasPlan = companionPlan != null, requestedPublic = request.isPlanPublic)

        if (request.companionSpec != null) {
            // delete-then-insert instead of update — consider optimizing to an upsert
            compPreferenceRepository.deleteAllByPost(post)
            saveCompPreference(post, request.companionSpec)
        }

        log.info("Post updated: ${post.uuid}")
        val region = regionCatalog.response(post.regionCode)
        return UpdatePostResponse.of(post, host, region, request.companionSpec, companionPlan?.uuid)
    }

    @Transactional
    fun updatePostStatus(postUuid: UUID, request: UpdatePostStatusRequest): UpdatePostStatusResponse {
        // Locked read: completeParty writes this same column under the lock, so a stale "not completed"
        // read would take a completed companion back to RECRUITING.
        val post = postRepository.lockVisibleByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        val hostUuid = currentUserProvider.uuid
        validateCurrentHost(post, hostUuid)

        if (request.status == PostStatus.COMPLETED) {
            companionService.completeLocked(post, hostUuid)
        } else {
            post.requireNotCompleted()
            post.status = request.status
        }
        log.info("Post status updated: uuid={} status={}", postUuid, request.status)
        return UpdatePostStatusResponse.of(post)
    }

    // Post writes follow the party's current host (CompanionMember.isCurrentHost), never the writer.
    private fun validateCurrentHost(post: Post, userUuid: UUID) {
        val membership = companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, userUuid)
        if (membership?.isCurrentHost() != true) {
            throw PostUpdateAccessDeniedException(post.uuid, userUuid)
        }
    }

    private fun validatePublishable(post: Post, userUuid: UUID) {
        val membership = companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, userUuid)
        if (membership?.isCurrentHost() != true) {
            throw PartyUpdateAccessDeniedException(post.legacyPartyUuid, userUuid)
        }
        post.requireNotCompleted()
        if (!post.hidden) throw PartyPostAlreadyExistsException(post.legacyPartyUuid)
    }

    private fun requireCurrentUser(): User {
        val uuid = currentUserProvider.uuid
        return userRepository.findByUuid(uuid) ?: throw UserNotFoundException(uuid)
    }

    private data class PostContextMaps(
        val compPrefsMap: Map<Long, List<CompPreference>>,
        val myStatusMap: Map<UUID, PostApplicationStatus>,
        val viewCountMap: Map<Long, Long>,
        val hostMap: Map<UUID, User>,
        val companionPlanMap: Map<Long, CompanionPlan>,
        val viewerUuid: UUID,
    )

    private fun loadPostContextMaps(posts: List<Post>, currentUserUuid: UUID): PostContextMaps {
        val partyUuids = posts.map { it.legacyPartyUuid }
        return PostContextMaps(
            compPrefsMap = compPreferenceRepository.findAllByPostIn(posts).groupBy { it.post.id },
            myStatusMap = companionService.viewerApplicationStatuses(partyUuids, currentUserUuid),
            viewCountMap = postViewService.getViewCounts(posts.map { it.id }),
            hostMap = findCurrentHosts(partyUuids),
            companionPlanMap = companionPlanReader.plansByPostId(posts),
            viewerUuid = currentUserUuid,
        )
    }

    private fun findCurrentHosts(partyUuids: List<UUID>): Map<UUID, User> =
        companionMemberRepository
            .findAllWithUserByPartyUuidInAndRoleAndMemberStatus(partyUuids, CompanionRole.HOST, MemberStatus.JOINED)
            .associate { it.post.legacyPartyUuid to it.user }

    // Null when the party has no current host: a completed party's host may leave, and the role row
    // then stays HOST with status LEFT. The post has no representative of its own to show instead.
    private fun findCurrentHost(post: Post): User? = findCurrentHosts(listOf(post.legacyPartyUuid))[post.legacyPartyUuid]

    private fun buildGetPostResponse(post: Post, views: Long): GetPostResponse {
        val companionSpec = compPreferenceRepository.findAllByPost(post).toCompanionSpec()
        val companionPlan = companionPlanReader.find(post.legacyPartyUuid)
        val plan = resolvePlanView(post, companionPlan) { companionPlanReader.response(post, it) }
        val myApplicationStatus = companionService
            .viewerApplicationStatuses(listOf(post.legacyPartyUuid), currentUserProvider.uuid)[post.legacyPartyUuid]
        val region = regionCatalog.response(post.regionCode)
        val host = findCurrentHost(post)
        return GetPostResponse.of(
            post, host, region, companionSpec, views, companionPlan?.uuid, plan, myApplicationStatus,
        )
    }

    private fun buildGetPostResponse(post: Post, ctx: PostContextMaps): GetPostResponse {
        val companionSpec = (ctx.compPrefsMap[post.id] ?: emptyList()).toCompanionSpec()
        // Lists carry no markers (each one would add its store summary); the plan screen reads them through
        // the party.
        val companionPlan = ctx.companionPlanMap[post.id]
        val plan = resolvePlanView(post, companionPlan) { companionPlanReader.listedResponse(post, it) }
        val myApplicationStatus = ctx.myStatusMap[post.legacyPartyUuid]
        val views = ctx.viewCountMap[post.id] ?: 0L
        val region = regionCatalog.response(post.regionCode)
        val host = ctx.hostMap[post.legacyPartyUuid]
        return GetPostResponse.of(
            post, host, region, companionSpec, views, companionPlan?.uuid, plan, myApplicationStatus,
        )
    }

    /**
     * The party's plan when the post shows it publicly, cut to the party's itinerary for every viewer
     * ([PlanPartyWindow]): day 1 = the party's first day, an empty plan when no marker falls on its days.
     * A completed party shows the same plan; writes to it stop at completion.
     */
    private fun resolvePlanView(
        post: Post,
        companionPlan: CompanionPlan?,
        build: (CompanionPlan) -> GetPlanResponse,
    ): GetPlanResponse? {
        if (!post.showsPlan || companionPlan == null) return null
        return PlanPartyWindow.cut(build(companionPlan), post.itinStart, post.itinFinish)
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
