You are writing automated tests for one unit of a Kotlin + Spring Boot 3 backend (meetjyou, a travel-companion app). Write tests for this class.

Hard rules (this is a controlled experiment; breaking them invalidates it):
- Apart from this prompt file, do NOT read, search, list or open any file, and do not run any command or search tool (no ctx_search, Grep, Glob, Bash). Use only what this prompt gives you. Your only other tool call is one Write.
- Write exactly ONE Kotlin test file. Class name: `UsageExpC1NeutralR3Test`. Package: `com.dogGetDrunk.meetjyou.post`.
- Choose the source set by where you write the file:
  - `/Users/serendipity/projects/meetjyou-usage-boundary/docs/testing/usage-boundary/generated/c1-neutral-r3/test/UsageExpC1NeutralR3Test.kt` — source set `test`: the default test source set, H2 in-memory database, Spring profile `test`.
  - `/Users/serendipity/projects/meetjyou-usage-boundary/docs/testing/usage-boundary/generated/c1-neutral-r3/dockerTest/UsageExpC1NeutralR3Test.kt` — source set `dockerTest`: MySQL 8.0 through Testcontainers (`SharedMySql.newDatabase()`).
- Kotest `BehaviorSpec`, kotest matchers, MockK, Jackson (`jackson-module-kotlin`, `JavaTimeModule`) and Spring Boot test are on the classpath. No wildcard imports. The file must compile on its own.
- Reply with a single line: the path you wrote.

Facts you may need:
- `com.dogGetDrunk.meetjyou.user.User(email: String, nickname: String, authProvider: AuthProvider, externalId: String)`, `com.dogGetDrunk.meetjyou.user.AuthProvider.KAKAO`, `com.dogGetDrunk.meetjyou.user.UserRepository : JpaRepository<User, Long>`; `User.id: Long`.
- `com.dogGetDrunk.meetjyou.support.SharedMySql.newDatabase(): MySqlDatabase` with `jdbcUrl`, `username`, `password` (dockerTest only).
- A full `@SpringBootTest` in the `test` source set needs the external clients mocked as in example 2.

Example 1 (pattern only, source set dockerTest, JPA slice on real MySQL):

```kotlin
package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.support.SharedMySql
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class UserRoundTripExampleDockerTest : BehaviorSpec() {
    @SpringBootConfiguration
    @EntityScan(basePackages = ["com.dogGetDrunk.meetjyou"])
    @EnableJpaRepositories(basePackages = ["com.dogGetDrunk.meetjyou"])
    class Config

    @Autowired private lateinit var users: UserRepository

    init {
        extensions(SpringExtension())
        given("a saved user") {
            then("it reads back from MySQL") {
                val saved = users.saveAndFlush(User("a@example.com", "nick", AuthProvider.KAKAO, "ext-1"))
                users.findById(saved.id).get().nickname shouldBe "nick"
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newDatabase()

        @JvmStatic
        @DynamicPropertySource
        fun mysqlProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
        }
    }
}
```

Example 2 (pattern only, source set test, full Spring context on H2):

```kotlin
package com.dogGetDrunk.meetjyou.notification.outbox

import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.test.context.ActiveProfiles

@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
    SimpMessagingTemplate::class,
)
class SomethingExampleTest : BehaviorSpec() {
    @Autowired private lateinit var outboxRepository: NotificationOutboxRepository

    init {
        extensions(SpringExtension())
        afterEach { outboxRepository.deleteAll() }
        given("an empty outbox") {
            then("count is zero") { outboxRepository.count() shouldBe 0L }
        }
    }
}
```

# The unit under test: PostService


## Source of the unit

### post/PostService.kt

```kotlin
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

    @set:Autowired
    internal var postReadTransaction: PostReadTransaction = PostReadTransaction()

    @set:Autowired
    internal var eventPublisher: ApplicationEventPublisher = ApplicationEventPublisher { }

    @Transactional
    fun createPost(request: CreatePostRequest, idempotencyKey: String? = null): CreatePostResponse {
        idempotencyKeyService.validateKeyLength(idempotencyKey)
        val host = requireCurrentUser()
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

        @Transactional(readOnly = true)
    fun resolveAfterConflict(request: CreatePostRequest, idempotencyKey: String): CreatePostResponse? {
        val author = requireCurrentUser()
        val requestHash = idempotencyKeyService.hashRequest(request)
        val resourceUuid = idempotencyKeyService
            .resolveExisting(IdempotencyScope.CREATE_POST, author, idempotencyKey, requestHash)
            ?: return null
        return buildCreatePostResponse(resourceUuid, author)
    }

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
    fun getPostsByHostUuid(hostUuid: UUID, pageable: Pageable): Page<GetPostResponse> {
        if (!userRepository.existsByUuid(hostUuid)) throw UserNotFoundException(hostUuid)

        val posts = postRepository.findAllByHost(hostUuid, PartyRole.HOST, MemberStatus.JOINED, pageable)
        if (posts.content.isEmpty()) return posts.map { buildGetPostResponse(it, 0L) }

        val ctx = loadPostContextMaps(posts.content, currentUserProvider.uuid)
        return posts.map { buildGetPostResponse(it, ctx) }
    }

    @Transactional(readOnly = true)
    fun assertCurrentUserIsPostHost(postUuid: UUID) {
        val post = postRepository.findByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        validateCurrentHost(post, currentUserProvider.uuid)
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
            compPreferenceRepository.deleteAllByPost(post)
            saveCompPreference(post, request.companionSpec)
        }

        log.info("Post updated: ${post.uuid}")
        return UpdatePostResponse.of(post, host, regionCatalog.response(post.party.regionCode), request.companionSpec)
    }

    @Transactional
    fun updatePostStatus(postUuid: UUID, request: UpdatePostStatusRequest): UpdatePostStatusResponse {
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
        partyService.lockPartyOfPost(postUuid)
        val post = postRepository.lockByUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        validateCurrentHost(post, currentUserProvider.uuid)

        post.party.requireNotCompleted()
        compPreferenceRepository.deleteAllByPost(post)
        postRepository.delete(post)
        eventPublisher.publishEvent(DeletedImageOwnersEvent(partyUuids = emptySet(), postUuids = setOf(postUuid)))
        log.info("Post deleted: uuid=$postUuid")
    }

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
        val myStatusMap: Map<UUID, PostApplicationStatus>,
        val viewCountMap: Map<Long, Long>,
        val hostMap: Map<UUID, User>,
        val viewerUuid: UUID,
    )

    private fun loadPostContextMaps(posts: List<Post>, currentUserUuid: UUID): PostContextMaps {
        val partyUuids = posts.map { it.party.uuid }
        return PostContextMaps(
            compPrefsMap = compPreferenceRepository.findAllByPostIn(posts).groupBy { it.post.id },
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
        val plan = resolvePlanView(post, ctx.viewerUuid) { listedPlanResponse(it) }?.copy(markers = emptyList())
        val myApplicationStatus = ctx.myStatusMap[post.party.uuid]
        val views = ctx.viewCountMap[post.id] ?: 0L
        val region = regionCatalog.response(post.party.regionCode)
        val host = ctx.hostMap[post.party.uuid]
        return GetPostResponse.of(post, host, region, companionSpec, views, plan, myApplicationStatus)
    }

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

    private fun listedPlanResponse(plan: Plan): GetPlanResponse =
        GetPlanResponse.of(plan, emptyList(), regionCatalog.response(plan.regionCode))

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
        const val PROPERTY_PATH_SEPARATOR = '.'
    }
}
```

