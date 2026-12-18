You are writing automated tests for one unit of a Kotlin + Spring Boot 3 backend (meetjyou, a travel-companion app). Write tests for this class.

Two required parts of the tests for this unit:

1. Where the unit's output goes.
   Before writing tests, list every consumer of the unit: each caller, and what it does with what the
   unit gives it (returns it in an HTTP response, serializes it for hashing, caching, messaging or
   logging, stores it, sends it to another service, compares it). For each consumer, write at least one
   test that uses the unit the way that consumer does, through the same real mechanism (the same
   serializer and its configuration, the same repository, the same framework entry point), and asserts
   what that consumer relies on. A type that the code reads from one format may be written back to it by
   a consumer: test every direction a consumer uses, not only the one the unit's own code shows.

2. The real database, when the unit persists or reads data.
   At least one test runs against the same database engine and schema as production
   (the dockerTest source set: MySQL 8.0 through Testcontainers, schema from the Flyway migrations, SharedMySql.newDatabase()), not only against an in-memory database whose schema is generated from the
   entity mappings. Differences between an entity mapping and the real column (type, length,
   nullability, constraint names, generated values) show only there. Write and then read back every
   mapped field at least once.

Hard rules (this is a controlled experiment; breaking them invalidates it):
- Apart from this prompt file, do NOT read, search, list or open any file, and do not run any command or search tool (no ctx_search, Grep, Glob, Bash). Use only what this prompt gives you. Your only other tool call is one Write.
- Write exactly ONE Kotlin test file. Class name: `UsageExpC1SlotsR3Test`. Package: `com.dogGetDrunk.meetjyou.post`.
- Choose the source set by where you write the file:
  - `/Users/serendipity/projects/meetjyou-usage-boundary/docs/testing/usage-boundary/generated/c1-slots-r3/test/UsageExpC1SlotsR3Test.kt` — source set `test`: the default test source set, H2 in-memory database, Spring profile `test`.
  - `/Users/serendipity/projects/meetjyou-usage-boundary/docs/testing/usage-boundary/generated/c1-slots-r3/dockerTest/UsageExpC1SlotsR3Test.kt` — source set `dockerTest`: MySQL 8.0 through Testcontainers (`SharedMySql.newDatabase()`).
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

## Consumers of the unit

### cloud/oracle/OracleObjectStorageController.kt

```kotlin
package com.dogGetDrunk.meetjyou.cloud.oracle

import com.dogGetDrunk.meetjyou.cloud.oracle.dto.BulkRequest
import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.image.cloud.oracle.service.PartyImgService
import com.dogGetDrunk.meetjyou.image.cloud.oracle.service.PostImgService
import com.dogGetDrunk.meetjyou.party.PartyImageDownloadService
import com.dogGetDrunk.meetjyou.party.PartyService
import com.dogGetDrunk.meetjyou.post.PostService
import com.dogGetDrunk.meetjyou.user.UserProfileImageService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import com.dogGetDrunk.meetjyou.config.RestControllerV1
import org.springframework.web.bind.annotation.RequestMapping
import java.util.UUID

@RestControllerV1
@RequestMapping
@Tag(name = "이미지 API", description = "프로필, 모집글, 파티 이미지 관련 API를 제공합니다.")
class OracleObjectStorageController(
    private val postImgService: PostImgService,
    private val partyImgService: PartyImgService,
    private val postService: PostService,
    private val partyService: PartyService,
    private val partyImageDownloadService: PartyImageDownloadService,
    private val userProfileImageService: UserProfileImageService,
) {
    @Operation(
        summary = "유저 프로필 이미지 업로드 PAR URL 생성",
        description = "유저 프로필 이미지(원본 및 썸네일) 업로드를 위한 PAR URL을 생성합니다.",
    )
    @PostMapping("/users/me/img/profile/par/upload")
    fun createUserImgUploadPar(): ResponseEntity<List<ParResponse>> {
        val response = userProfileImageService.createUploadPars()
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "유저 프로필 원본 이미지 다운로드 PAR URL 생성",
        description = "탈퇴 신청 이후 회원, 없는 회원, 사진 없는 회원은 구분 없이 404(PROFILE_IMAGE_NOT_FOUND)를 반환합니다.",
    )
    @PostMapping("/users/{userUuid}/img/profile/original/par/download")
    fun createUserOriginalImgDownloadPar(
        @PathVariable userUuid: UUID,
    ): ResponseEntity<ParResponse> {
        val response = userProfileImageService.resolveOriginal(userUuid)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "유저 프로필 썸네일 이미지 다운로드 PAR URL 생성",
        description = "요청 순서대로 PAR URL을 생성합니다. 탈퇴 신청 이후 회원, 없는 회원, 사진 없는 회원 자리는 null입니다.",
    )
    @PostMapping("/users/img/profile/thumbnail/par/download")
    fun createUserThumbnailImgDownloadPar(
        @Valid @RequestBody request: BulkRequest,
    ): ResponseEntity<List<ParResponse?>> {
        val response = userProfileImageService.resolveThumbnails(request.uuid)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "유저 프로필 이미지 삭제",
        description = "유저 프로필 이미지(원본 및 썸네일)를 삭제합니다.",
    )
    @DeleteMapping("/users/me/img/profile")
    fun deleteUserProfileImg(): ResponseEntity<Unit> {
        userProfileImageService.delete()
        return ResponseEntity.noContent().build()
    }

    @Operation(
        summary = "모집글 이미지 업로드 PAR URL 생성",
        description = "모집글 이미지(원본 및 썸네일) 업로드를 위한 PAR URL을 생성합니다.",
    )
    @PostMapping("/posts/{postUuid}/img/par/upload")
    fun createPostImgUploadPar(
        @PathVariable postUuid: UUID,
    ): ResponseEntity<List<ParResponse>> {
        postService.assertCurrentUserIsPostHost(postUuid)

        val response = postImgService.createPostImgUploadPars(postUuid)
        return ResponseEntity.ok(response)
    }

    @Operation(summary = "모집글 원본 이미지 다운로드 PAR URL 생성")
    @PostMapping("/posts/{postUuid}/img/original/par/download")
    fun createPostOriginalImgDownloadPar(
        @PathVariable postUuid: UUID,
    ): ResponseEntity<ParResponse> {
        val response = postImgService.createPostOriginalImgDownloadPars(postUuid)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "모집글 썸네일 이미지 다운로드 PAR URL 생성",
        description = "1개 이상의 모집글 썸네일 이미지 다운로드를 위한 PAR URL을 생성합니다.",
    )
    @PostMapping("/posts/img/thumbnail/par/download")
    fun createPostThumbnailImgDownloadPar(
        @Valid @RequestBody request: BulkRequest,
    ): ResponseEntity<List<ParResponse>> {
        val response = postImgService.createPostThumbnailImgDownloadPars(request.uuid)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "모집글 이미지 삭제",
        description = "모집글 이미지(원본 및 썸네일)를 삭제합니다.",
    )
    @DeleteMapping("/posts/{postUuid}/img")
    fun deletePostImg(
        @PathVariable postUuid: UUID,
    ): ResponseEntity<Unit> {
        postService.assertCurrentUserIsPostHost(postUuid)

        postImgService.deletePostImg(postUuid)
        return ResponseEntity.noContent().build()
    }

    @Operation(
        summary = "파티 이미지 업로드 PAR URL 생성",
        description = "파티 이미지(원본 및 썸네일) 업로드를 위한 PAR URL을 생성합니다.",
    )
    @PostMapping("/parties/{partyUuid}/img/par/upload")
    fun createPartyImgUploadPar(
        @PathVariable partyUuid: UUID,
    ): ResponseEntity<List<ParResponse>> {
        partyService.assertCurrentUserIsHost(partyUuid)

        val response = partyImgService.createPartyImgUploadPars(partyUuid)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "파티 원본 이미지 다운로드 PAR URL 생성",
        description = "파티가 자체 이미지를 보유하지 않은 경우 연결된 모집글의 이미지를 대신 반환하며, 호스트가 이미지를 삭제한 경우 204를 반환합니다.",
    )
    @PostMapping("/parties/{partyUuid}/img/original/par/download")
    fun createPartyOriginalImgDownloadPar(
        @PathVariable partyUuid: UUID,
    ): ResponseEntity<ParResponse> {
        val response = partyImageDownloadService.resolveOriginal(partyUuid)
            ?: return ResponseEntity.noContent().build()
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "파티 썸네일 이미지 다운로드 PAR URL 생성",
        description = "1개 이상의 파티 썸네일 이미지 다운로드를 위한 PAR URL을 생성합니다. 이미지가 없는 파티는 null로 반환됩니다.",
    )
    @PostMapping("/parties/img/thumbnail/par/download")
    fun createPartyThumbnailImgDownloadPar(
        @Valid @RequestBody request: BulkRequest,
    ): ResponseEntity<List<ParResponse?>> {
        val response = partyImageDownloadService.resolveThumbnails(request.uuid)
        return ResponseEntity.ok(response)
    }

    @Operation(
        summary = "파티 이미지 삭제",
        description = "파티 이미지(원본 및 썸네일)를 삭제합니다.",
    )
    @DeleteMapping("/parties/{partyUuid}/img")
    fun deletePartyImg(
        @PathVariable partyUuid: UUID,
    ): ResponseEntity<Unit> {
        partyService.assertCurrentUserIsHost(partyUuid)

        partyImgService.deletePartyImg(partyUuid)
        partyService.clearPartyImageState(partyUuid)
        return ResponseEntity.noContent().build()
    }
}
```
### common/idempotency/IdempotencyKeyService.kt

```kotlin
package com.dogGetDrunk.meetjyou.common.idempotency

import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.common.exception.business.idempotency.IdempotencyKeyConflictException
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.util.UUID

@Service
class IdempotencyKeyService(
    private val idempotencyKeyRepository: IdempotencyKeyRepository,
    private val objectMapper: ObjectMapper,
) {
    fun validateKeyLength(key: String?) {
        if (key != null && key.length > MAX_KEY_LENGTH) {
            throw InvalidInputException(
                value = "Idempotency-Key length=${key.length}",
                message = "Idempotency-Key must be at most $MAX_KEY_LENGTH characters",
            )
        }
    }

    fun hashRequest(request: Any): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(objectMapper.writeValueAsBytes(request))
        return digest.joinToString("") { "%02x".format(it) }
    }

    @Transactional(readOnly = true)
    fun resolveExisting(scope: IdempotencyScope, user: User, key: String, requestHash: String): UUID? {
        val existing = idempotencyKeyRepository.findByScopeAndUser_IdAndIdempotencyKey(scope, user.id, key)
            ?: return null
        if (existing.requestHash != requestHash) throw IdempotencyKeyConflictException(key)
        return existing.resourceUuid
    }

    fun record(scope: IdempotencyScope, user: User, key: String, resourceUuid: UUID, requestHash: String) {
        idempotencyKeyRepository.save(
            IdempotencyKey(
                scope = scope,
                user = user,
                idempotencyKey = key,
                resourceUuid = resourceUuid,
                requestHash = requestHash,
            )
        )
    }

    companion object {
        const val MAX_KEY_LENGTH = 255
    }
}
```
### party/PartyInfoService.kt

```kotlin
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

@Service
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
        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val userUuid = currentUserProvider.uuid
        validateCurrentHost(partyUuid, userUuid)
        party.requireNotCompleted()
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
```
### party/PartyService.kt

```kotlin
package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.chat.connection.ChatAccessRevocationReason
import com.dogGetDrunk.meetjyou.common.exception.business.party.HostBanNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.InactiveMemberBanException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyFullException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinAlreadyMemberException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinBannedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinRequestNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyMemberAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyRecruitmentClosedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.SelfBanNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PostNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.UserNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.plan.PlanReadAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinCancelNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinRejectedCooldownException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.notification.NotificationPayload
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.event.NotificationEvent
import com.dogGetDrunk.meetjyou.party.dto.GetMyPartyResponse
import com.dogGetDrunk.meetjyou.party.dto.GetPartyResponse
import com.dogGetDrunk.meetjyou.party.dto.GetPendingJoinRequestsResponse
import com.dogGetDrunk.meetjyou.party.dto.JoinPartyResponse
import com.dogGetDrunk.meetjyou.party.dto.JoinRequestStatus
import com.dogGetDrunk.meetjyou.party.dto.MyApplicationResponse
import com.dogGetDrunk.meetjyou.party.dto.PartyMemberResponse
import com.dogGetDrunk.meetjyou.party.dto.PartyNoticeResponse
import com.dogGetDrunk.meetjyou.party.dto.PendingJoinRequest
import com.dogGetDrunk.meetjyou.party.dto.UpdatePartyNameRequest
import com.dogGetDrunk.meetjyou.party.dto.UpdatePartyNoticeRequest
import com.dogGetDrunk.meetjyou.party.dto.UpdatePartyResponse
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import com.dogGetDrunk.meetjyou.partyapplication.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.partyapplication.ApplicationSort
import com.dogGetDrunk.meetjyou.partyapplication.ApplicationStatus
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplication
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplicationRepository
import com.dogGetDrunk.meetjyou.partyapplication.PostApplicationStatus
import com.dogGetDrunk.meetjyou.userparty.MemberStatus
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.Duration
import java.util.UUID

@Suppress("LongParameterList")
@Service
class PartyService(
    private val partyRepository: PartyRepository,
    private val postRepository: PostRepository,
    private val markerRepository: MarkerRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val chatParticipantService: ChatParticipantService,
    private val chatRoomEventBroadcaster: ChatRoomEventBroadcaster,
    private val userPartyRepository: UserPartyRepository,
    private val partyApplicationRepository: PartyApplicationRepository,
    private val applicationInboxRepository: ApplicationInboxRepository,
    private val userRepository: UserRepository,
    private val publisher: ApplicationEventPublisher,
    private val objectMapper: ObjectMapper,
    private val currentUserProvider: CurrentUserProvider,
    private val regionCatalog: RegionCatalog,
) {
    private val log = LoggerFactory.getLogger(PartyService::class.java)

    @Transactional(readOnly = true)
    fun getPartyByUuid(uuid: UUID): GetPartyResponse {
        val party = partyRepository.findByUuid(uuid) ?: throw PartyNotFoundException(uuid)
        val snapshot = readPlanSnapshot(party)?.let { resolveSnapshotView(party, it) }

        return GetPartyResponse.of(party, regionCatalog.response(party.regionCode), snapshot)
    }

        @Transactional(readOnly = true)
    fun getPartyPlan(partyUuid: UUID): GetPlanResponse {
        val party = requireParty(partyUuid)
        val plan = resolvePartyPlan(party) ?: throw PlanNotFoundException(partyUuid, "Party $partyUuid has no plan")
        val viewerUuid = currentUserProvider.uuid
        if (plan.userUuid == viewerUuid) return plan
        validatePartyPlanAccess(party, plan, viewerUuid)
        return PlanPartyWindow.cut(plan, party.itinStart, party.itinFinish)
    }

        fun readPlanSnapshot(party: Party): GetPlanResponse? {
        val snapshot = party.planSnapshot ?: return null
        return runCatching { objectMapper.readValue(snapshot, GetPlanResponse::class.java) }
            .onFailure { log.warn("Failed to deserialize plan snapshot. partyUuid={}", party.uuid, it) }
            .getOrNull()
    }

    private fun resolvePartyPlan(party: Party): GetPlanResponse? {
        if (party.progressStatus == PartyProgressStatus.COMPLETED) return readPlanSnapshot(party)
        return party.plan?.let { buildPlanResponse(it) }
    }

    private fun resolveSnapshotView(party: Party, snapshot: GetPlanResponse): GetPlanResponse? {
        val viewerUuid = currentUserProvider.uuid
        return when {
            snapshot.userUuid == viewerUuid -> snapshot
            canViewPartyPlan(party, viewerUuid) -> PlanPartyWindow.cut(snapshot, party.itinStart, party.itinFinish)
            else -> null
        }
    }

    private fun validatePartyPlanAccess(party: Party, plan: GetPlanResponse, viewerUuid: UUID) {
        if (!canViewPartyPlan(party, viewerUuid)) {
            throw PlanReadAccessDeniedException(plan.uuid, viewerUuid)
        }
    }

    private fun canViewPartyPlan(party: Party, viewerUuid: UUID): Boolean {
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(party.uuid, viewerUuid)
        if (membership?.memberStatus == MemberStatus.JOINED) return true
        return postRepository.findByParty_Uuid(party.uuid)?.isPlanPublic == true
    }

    private fun buildPlanResponse(plan: Plan): GetPlanResponse {
        val markers = markerRepository.findAllByPlan_UuidOrderByDayNumAscIdxAsc(plan.uuid)
        return GetPlanResponse.of(plan, markers, regionCatalog.response(plan.regionCode))
    }

    @Transactional(readOnly = true)
    fun getAllParties(pageable: Pageable): Page<GetPartyResponse> {
        return partyRepository.findAllWithPlan(pageable).map { toResponse(it) }
    }

    @Transactional(readOnly = true)
    fun getPartiesByPlanUuid(planUuid: UUID, pageable: Pageable): Page<GetPartyResponse> {
        return partyRepository.findAllByPlanUuidWithPlan(planUuid, pageable).map { toResponse(it) }
    }

    @Transactional(readOnly = true)
    fun getPartiesByUserUuid(userUuid: UUID, pageable: Pageable): Page<GetPartyResponse> {
        return userPartyRepository.findAllWithPartyByUserUuid(userUuid, pageable).map { toResponse(it.party) }
    }

    private fun toResponse(party: Party): GetPartyResponse =
        GetPartyResponse.of(party, regionCatalog.response(party.regionCode))

    @Transactional(readOnly = true)
    fun getMyParties(pageable: Pageable): Page<GetMyPartyResponse> {
        val userUuid = currentUserProvider.uuid
        val membershipPage =
            userPartyRepository.findAllWithPartyByUserUuidAndMemberStatus(userUuid, MemberStatus.JOINED, pageable)
        val partyUuids = membershipPage.content.map { it.party.uuid }
        val roomByPartyUuid = chatRoomRepository.findAllWithPartyByPartyUuidIn(partyUuids)
            .associateBy { it.party.uuid }
        val appliedAt = acceptedApplicationTimes(membershipPage.content)
        return membershipPage.map { userParty ->
            val chatRoom = roomByPartyUuid[userParty.party.uuid]
                ?: throw ChatRoomNotFoundException(userParty.party.uuid.toString())
            val region = regionCatalog.response(userParty.party.regionCode)
            val applied = appliedAt[userParty.party.id to userParty.user.id] ?: userParty.joinedAt
            GetMyPartyResponse.of(userParty, region, chatRoom, applied)
        }
    }

    @Transactional
    fun requestJoinParty(partyUuid: UUID, applicationNote: String?): JoinPartyResponse {
        val userUuid = currentUserProvider.uuid
        log.info("Party join requested. partyUuid={}, userUuid={}", partyUuid, userUuid)

        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        party.requireNotCompleted()
        validateJoinable(party)
        validateNotMember(partyUuid, userUuid)

        val application = resolveApplication(party, userUuid, applicationNote)
        notifyHostOfJoinRequest(party, partyUuid, userUuid, application)

        log.info("Party join request submitted. partyUuid={}, userUuid={}", partyUuid, userUuid)
        return JoinPartyResponse(partyUuid = partyUuid, status = "PENDING")
    }

    private fun validateJoinable(party: Party) {
        if (party.recruitmentStatus != PartyRecruitmentStatus.OPEN) {
            throw PartyRecruitmentClosedException(party.uuid)
        }
        if (party.joined >= party.capacity) {
            throw PartyFullException(party.uuid)
        }
    }

    private fun validateNotMember(partyUuid: UUID, userUuid: UUID) {
        val status = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)?.memberStatus ?: return
        throw when (status) {
            MemberStatus.JOINED -> PartyJoinAlreadyMemberException(partyUuid, userUuid)
            MemberStatus.BANNED -> PartyJoinBannedException(partyUuid, userUuid)
            MemberStatus.LEFT -> PartyJoinNotAllowedException(partyUuid, userUuid)
        }
    }

    private fun resolveApplication(party: Party, userUuid: UUID, applicationNote: String?): PartyApplication {
        val latest = partyApplicationRepository.findFirstByPartyUuidAndApplicantUuidOrderByIdDesc(party.uuid, userUuid)
        if (latest?.isPending() == true) return latest
        if (latest?.status == ApplicationStatus.REJECTED &&
            latest.statusChangedAt.isAfter(Instant.now().minus(REAPPLY_COOLDOWN))
        ) {
            throw PartyJoinRejectedCooldownException(party.uuid, userUuid)
        }
        val user = userRepository.findByUuid(userUuid) ?: throw UserNotFoundException(userUuid)
        return partyApplicationRepository.save(PartyApplication.submit(party, user, applicationNote))
    }

    private fun notifyHostOfJoinRequest(party: Party, partyUuid: UUID, userUuid: UUID, application: PartyApplication) {
        userPartyRepository.findByParty_UuidAndRole(partyUuid, PartyRole.HOST)?.let { host ->
            val applicant = userRepository.findByUuid(userUuid) ?: throw UserNotFoundException(userUuid)
            val appliedAt = application.appliedAt.toString()
            publisher.publishEvent(
                NotificationEvent(
                    userUuid = host.user.uuid,
                    payload = NotificationPayload(
                        type = NotificationType.PARTY_JOIN_REQUEST,
                        bodyArgs = mapOf("applicant" to applicant.nickname),
                        data = mapOf(
                            "partyUuid" to partyUuid.toString(),
                            "partyName" to party.name,
                            "applicantUuid" to userUuid.toString(),
                            "applicantNickname" to applicant.nickname,
                            "appliedAt" to appliedAt,
                            "requestedAt" to appliedAt,
                        ),
                        dedupKey = "join_request:${partyUuid}:${userUuid}:${application.id}",
                    ),
                )
            )
        }
    }

    @Transactional
    fun cancelJoinRequest(partyUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        log.info("Party join cancellation requested. partyUuid={}, userUuid={}", partyUuid, userUuid)
        lockNotCompletedPartyForCancel(partyUuid, userUuid)
        val application = lockLatestApplication(partyUuid, userUuid)
            ?: throw PartyJoinRequestNotFoundException(partyUuid, userUuid)
        if (!application.isPending()) {
            throw PartyJoinCancelNotAllowedException(partyUuid, userUuid)
        }
        partyApplicationRepository.deleteAllByIdIn(listOf(application.id))
        log.info("Party join cancelled. partyUuid={}, userUuid={}", partyUuid, userUuid)
    }

    private fun lockNotCompletedPartyForCancel(partyUuid: UUID, userUuid: UUID) {
        val party = partyRepository.lockByUuid(partyUuid)
            ?: throw PartyJoinRequestNotFoundException(partyUuid, userUuid)
        party.requireNotCompleted()
    }

    @Transactional
    fun approveJoinRequest(partyUuid: UUID, applicantUuid: UUID) {
        val hostUuid = currentUserProvider.uuid
        log.info("Join request approval requested. partyUuid={}, hostUuid={}, applicantUuid={}", partyUuid, hostUuid, applicantUuid)

        requireActiveHostMembership(partyUuid, hostUuid)
        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)

        val latest = lockLatestApplication(partyUuid, applicantUuid)
        if (isApprovalRetry(latest, partyUuid, applicantUuid)) {
            log.info("Join request already approved; treating retry as success. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
            return
        }
        party.requireNotCompleted()
        val request = requirePendingApplication(latest, partyUuid, applicantUuid)
        if (party.joined >= party.capacity) {
            throw PartyFullException(partyUuid)
        }

        val now = Instant.now()
        request.accept(now)
        userPartyRepository.save(UserParty.acceptedMember(party, request.applicant, now))
        party.joined++
        enterChatRoom(partyUuid, applicantUuid)
        notifyApplicantApproved(party, partyUuid, applicantUuid)
        notifyExistingMembersOfNewMember(partyUuid, applicantUuid)

        log.info("Join request approved. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
    }

    private fun isApprovalRetry(request: PartyApplication?, partyUuid: UUID, applicantUuid: UUID): Boolean =
        request?.status == ApplicationStatus.ACCEPTED &&
            userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, applicantUuid)?.isActiveMember() == true

    private fun requirePendingApplication(
        request: PartyApplication?,
        partyUuid: UUID,
        applicantUuid: UUID,
    ): PartyApplication =
        request?.takeIf { it.isPending() } ?: throw PartyJoinRequestNotFoundException(partyUuid, applicantUuid)

    private fun lockLatestApplication(partyUuid: UUID, applicantUuid: UUID): PartyApplication? {
        val latest =
            partyApplicationRepository.findFirstByPartyUuidAndApplicantUuidOrderByIdDesc(partyUuid, applicantUuid)
            ?: return null
        return partyApplicationRepository.lockById(latest.id)
    }

    private fun enterChatRoom(partyUuid: UUID, applicantUuid: UUID) {
        val chatRoom = chatRoomRepository.findByParty_Uuid(partyUuid) ?: return
        chatParticipantService.enterRoom(chatRoom.uuid, applicantUuid)
        chatRoomEventBroadcaster.broadcastMemberJoined(
            roomUuid = chatRoom.uuid,
            partyUuid = partyUuid,
            targetUserUuid = applicantUuid,
        )
    }

    private fun notifyApplicantApproved(party: Party, partyUuid: UUID, applicantUuid: UUID) {
        publisher.publishEvent(
            NotificationEvent(
                userUuid = applicantUuid,
                payload = NotificationPayload(
                    type = NotificationType.PARTY_JOIN_ACCEPTED,
                    bodyArgs = mapOf("partyName" to party.name),
                    data = mapOf(
                        "type" to "PARTY_JOIN_ACCEPTED",
                        "partyUuid" to partyUuid.toString(),
                        "partyName" to party.name,
                    ),
                    dedupKey = "join_accepted:${partyUuid}:${applicantUuid}",
                ),
            )
        )
    }

    private fun notifyExistingMembersOfNewMember(partyUuid: UUID, applicantUuid: UUID) {
        val applicant = userRepository.findByUuid(applicantUuid) ?: throw UserNotFoundException(applicantUuid)
        userPartyRepository.findAllWithUserByPartyUuidAndMemberStatus(partyUuid, MemberStatus.JOINED)
            .filter { it.user.uuid != applicantUuid }
            .forEach { membership ->
                publisher.publishEvent(
                    NotificationEvent(
                        userUuid = membership.user.uuid,
                        payload = NotificationPayload(
                            type = NotificationType.PARTY_MEMBER_JOINED,
                            bodyArgs = mapOf("member" to applicant.nickname),
                            data = mapOf("partyUuid" to partyUuid.toString()),
                        ),
                    )
                )
            }
    }

    @Transactional
    fun rejectJoinRequest(partyUuid: UUID, applicantUuid: UUID) {
        val hostUuid = currentUserProvider.uuid
        log.info("Join request rejection requested. partyUuid={}, hostUuid={}, applicantUuid={}", partyUuid, hostUuid, applicantUuid)

        requireActiveHostMembership(partyUuid, hostUuid)

        val request = lockLatestApplication(partyUuid, applicantUuid)
            ?: throw PartyJoinRequestNotFoundException(partyUuid, applicantUuid)

        when (request.status) {
            ApplicationStatus.REJECTED -> {
                log.info("Join request already rejected; treating retry as success. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
                return
            }
            ApplicationStatus.PENDING -> Unit
            ApplicationStatus.ACCEPTED -> throw PartyJoinRequestNotFoundException(partyUuid, applicantUuid)
        }

        request.reject()
        notifyApplicantRejected(request.party, applicantUuid, request, NotificationType.PARTY_JOIN_REJECTED)

        log.info("Join request rejected. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
    }

    private fun notifyApplicantRejected(party: Party, applicantUuid: UUID, application: PartyApplication, type: NotificationType) {
        publisher.publishEvent(
            NotificationEvent(
                userUuid = applicantUuid,
                payload = NotificationPayload(
                    type = type,
                    bodyArgs = mapOf("partyName" to party.name),
                    data = mapOf(
                        "type" to type.name,
                        "partyUuid" to party.uuid.toString(),
                        "partyName" to party.name,
                    ),
                    dedupKey = rejectionDedupKey(party.uuid, applicantUuid, application),
                ),
            )
        )
    }

        private fun rejectPendingRequests(party: Party, type: NotificationType): List<PartyApplication> {
        val pending = partyApplicationRepository.lockAllByPartyUuidAndStatus(party.uuid, ApplicationStatus.PENDING)
        if (pending.isEmpty()) {
            return pending
        }
        val applicantUuids = userRepository.findAllById(pending.map { it.applicant.id }).associate { it.id to it.uuid }
        pending.forEach { application ->
            application.reject()
            val applicantUuid = applicantUuids[application.applicant.id]
                ?: throw UserNotFoundException(application.applicant.id.toString())
            notifyApplicantRejected(party, applicantUuid, application, type)
        }
        log.info("Pending join requests rejected. partyUuid={}, count={}", party.uuid, pending.size)
        return pending
    }

    @Transactional(readOnly = true)
    fun getPendingJoinRequests(partyUuid: UUID): GetPendingJoinRequestsResponse {
        requireActiveHostMembership(partyUuid, currentUserProvider.uuid)

        val pending = partyApplicationRepository
            .findAllWithApplicantByPartyUuidAndStatus(partyUuid, ApplicationStatus.PENDING)
            .sortedWith(PENDING_ORDER)
        val postUuid = postRepository.findByParty_Uuid(partyUuid)?.uuid

        return GetPendingJoinRequestsResponse(
            partyUuid = partyUuid,
            postUuid = postUuid,
            requests = pending.map { application ->
                val applicant = UserDisplay.of(application.applicant)
                PendingJoinRequest(
                    userUuid = application.applicant.uuid,
                    nickname = applicant.nickname,
                    hasProfileImage = applicant.hasProfileImage,
                    isWithdrawn = applicant.isWithdrawn,
                    applicationNote = application.note,
                    appliedAt = application.appliedAt,
                )
            },
        )
    }

    @Transactional(readOnly = true)
    fun getPartyMembers(partyUuid: UUID): List<PartyMemberResponse> {
        val userUuid = currentUserProvider.uuid
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
        if (membership == null || !membership.isActiveMember()) {
            throw PartyMemberAccessDeniedException(partyUuid, userUuid)
        }

        val members = userPartyRepository.findAllWithUserByPartyUuidAndMemberStatus(partyUuid, MemberStatus.JOINED)
            .sortedWith(compareBy<UserParty>({ it.joinedAt }, { it.id }))
        val appliedAt = acceptedApplicationTimes(members)
        return members.map { PartyMemberResponse.of(it, appliedAt[it.party.id to it.user.id] ?: it.joinedAt) }
    }

        private fun acceptedApplicationTimes(memberships: List<UserParty>): Map<Pair<Long, Long>, Instant> {
        if (memberships.isEmpty()) return emptyMap()
        return partyApplicationRepository.findAllByPartyIdInAndApplicantIdInAndStatus(
            memberships.map { it.party.id }.toSet(),
            memberships.map { it.user.id }.toSet(),
            ApplicationStatus.ACCEPTED,
        ).associate { (it.party.id to it.applicant.id) to it.appliedAt }
    }

        @Transactional(readOnly = true)
    fun getPartyNotice(partyUuid: UUID): PartyNoticeResponse {
        val party = requireParty(partyUuid)
        val userUuid = currentUserProvider.uuid
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
        if (membership == null || !membership.isActiveMember()) {
            throw PartyMemberAccessDeniedException(partyUuid, userUuid)
        }
        return PartyNoticeResponse.of(party)
    }

        @Transactional
    fun updatePartyNotice(partyUuid: UUID, request: UpdatePartyNoticeRequest): PartyNoticeResponse {
        val userUuid = currentUserProvider.uuid
        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        requireActiveHostMembership(partyUuid, userUuid)
        party.requireNotCompleted()

        party.notice = request.content?.takeIf { it.isNotBlank() }
        log.info(
            "Party notice updated. partyUuid={}, userUuid={}, length={}",
            partyUuid,
            userUuid,
            party.notice?.length ?: 0,
        )
        return PartyNoticeResponse.of(party)
    }

    @Transactional(readOnly = true)
    fun getMyApplications(pageable: Pageable): Page<MyApplicationResponse> {
        val applicationPage = applicationInboxRepository.findAllSentByApplicantUuid(
            currentUserProvider.uuid,
            ApplicationSort.translate(pageable),
        )
        val partyUuids = applicationPage.content.map { it.party.uuid }
        val postByPartyUuid = postRepository.findAllByParty_UuidIn(partyUuids).associateBy { it.party.uuid }
        return applicationPage.map { application ->
            MyApplicationResponse(
                partyUuid = application.party.uuid,
                partyName = application.party.name,
                postUuid = postByPartyUuid[application.party.uuid]?.uuid,
                status = JoinRequestStatus.valueOf(application.status.name),
                applicationNote = application.note,
                appliedAt = application.appliedAt,
                statusChangedAt = application.statusChangedAt,
            )
        }
    }

        @Transactional(readOnly = true)
    fun viewerApplicationStatuses(partyUuids: List<UUID>, viewerUuid: UUID): Map<UUID, PostApplicationStatus> {
        if (partyUuids.isEmpty()) return emptyMap()
        val memberStatus = userPartyRepository.findAllByParty_UuidInAndUser_Uuid(partyUuids, viewerUuid)
            .associate { it.party.uuid to it.memberStatus }
        val applicationStatus =
            partyApplicationRepository.findLatestByApplicantUuidAndPartyUuidIn(viewerUuid, partyUuids)
            .associate { it.party.uuid to it.status }
        return partyUuids.mapNotNull { partyUuid ->
            PostApplicationStatus.of(memberStatus[partyUuid], applicationStatus[partyUuid])?.let { partyUuid to it }
        }.toMap()
    }

    @Transactional(readOnly = true)
    fun verifyPartyHost(partyUuid: UUID, userUuid: UUID): Boolean {
        val userParty = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
        return userParty?.isCurrentHost() == true
    }

    @Transactional(readOnly = true)
    fun assertCurrentUserIsHost(partyUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        if (!verifyPartyHost(partyUuid, userUuid)) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
        requireParty(partyUuid).requireNotCompleted()
    }

    @Transactional
    fun updatePartyName(partyUuid: UUID, request: UpdatePartyNameRequest): UpdatePartyResponse {
        val userUuid = currentUserProvider.uuid
        log.info("Party name update request received: uuid=$partyUuid by user=$userUuid")

        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        if (!verifyPartyHost(partyUuid, userUuid)) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
        party.requireNotCompleted()

        party.name = request.name
        log.info("Party name is updated: uuid=$partyUuid")
        return UpdatePartyResponse.of(party, regionCatalog.response(party.regionCode))
    }

    @Transactional
    fun completeParty(partyUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        log.info("Party completion requested. partyUuid={}, userUuid={}", partyUuid, userUuid)

        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val hostMembership = requireActiveHostMembership(partyUuid, userUuid)

        if (!hostMembership.isActiveMember()) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }

        if (party.progressStatus == PartyProgressStatus.COMPLETED) {
            return
        }

        party.complete()
        snapshotPlan(party)
        postRepository.findByParty_Uuid(partyUuid)?.completeRecruitment()
        rejectPendingRequests(party, NotificationType.PARTY_JOIN_AUTO_REJECTED)
        broadcastPartyCompleted(partyUuid, userUuid)

        log.info("Party completed. partyUuid={}, userUuid={}", partyUuid, userUuid)
    }

    @Transactional
    fun banMember(
        partyUuid: UUID,
        targetUserUuid: UUID,
    ) {
        val userUuid = currentUserProvider.uuid
        log.info(
            "Party member ban requested. partyUuid={}, userUuid={}, targetUserUuid={}",
            partyUuid,
            userUuid,
            targetUserUuid,
        )

        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        requireActiveHostMembership(partyUuid, userUuid)
        party.requireNotCompleted()

        if (userUuid == targetUserUuid) {
            throw SelfBanNotAllowedException(userUuid)
        }

        val targetMembership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, targetUserUuid)
            ?: throw UserNotFoundException(targetUserUuid)

        if (targetMembership.memberStatus == MemberStatus.BANNED) {
            log.info("Member already banned; treating retry as success. partyUuid={}, targetUserUuid={}", partyUuid, targetUserUuid)
            return
        }

        if (targetMembership.role == PartyRole.HOST) {
            throw HostBanNotAllowedException(targetUserUuid)
        }

        if (!targetMembership.isActiveMember()) {
            throw InactiveMemberBanException(targetUserUuid)
        }

        targetMembership.ban()
        party.joined--
        removeFromChatRoom(partyUuid, targetUserUuid, ChatAccessRevocationReason.MEMBER_BANNED)
        chatRoomRepository.findByParty_Uuid(partyUuid)?.let { chatRoom ->
            chatRoomEventBroadcaster.broadcastMemberBanned(
                roomUuid = chatRoom.uuid,
                partyUuid = partyUuid,
                actorUserUuid = userUuid,
                targetUserUuid = targetUserUuid,
            )
        }

        log.info(
            "Party member banned. partyUuid={}, userUuid={}, targetUserUuid={}",
            partyUuid,
            userUuid,
            targetUserUuid,
        )
    }

    @Transactional
    fun lockPartyOfPost(postUuid: UUID) {
        val partyUuid = partyRepository.findUuidByPostUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
    }

    @Transactional
    fun confirmPartyImage(partyUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        if (!verifyPartyHost(partyUuid, userUuid)) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
        val party = requireParty(partyUuid)
        party.requireNotCompleted()

        party.imageState = PartyImageState.CUSTOM
        log.info("Party image confirmed: uuid=$partyUuid")
    }

    @Transactional
    fun clearPartyImageState(partyUuid: UUID) {
        requireParty(partyUuid).imageState = PartyImageState.NONE
        log.info("Party image cleared: uuid=$partyUuid")
    }

    private fun broadcastPartyCompleted(partyUuid: UUID, actorUserUuid: UUID) {
        val chatRoom = chatRoomRepository.findByParty_Uuid(partyUuid) ?: return
        chatRoomEventBroadcaster.broadcastPartyCompleted(
            roomUuid = chatRoom.uuid,
            partyUuid = partyUuid,
            actorUserUuid = actorUserUuid,
        )
    }

    private fun snapshotPlan(party: Party) {
        val plan = party.plan ?: return
        party.planSnapshot = objectMapper.writeValueAsString(buildPlanResponse(plan))
    }

    private fun rejectionDedupKey(partyUuid: UUID, applicantUuid: UUID, application: PartyApplication): String =
        "join_rejected:${partyUuid}:${applicantUuid}:${application.id}"

    private fun requireParty(partyUuid: UUID): Party {
        return partyRepository.findByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
    }

    private fun requireActiveHostMembership(
        partyUuid: UUID,
        userUuid: UUID,
    ): UserParty {
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
            ?: throw PartyUpdateAccessDeniedException(partyUuid, userUuid)

        if (!membership.isCurrentHost()) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }

        return membership
    }

    private fun removeFromChatRoom(
        partyUuid: UUID,
        targetUserUuid: UUID,
        reason: ChatAccessRevocationReason,
    ) {
        val chatRoom = chatRoomRepository.findByParty_Uuid(partyUuid) ?: return
        chatParticipantService.removeParticipant(chatRoom.uuid, targetUserUuid, reason)
    }

    private companion object {
        val PENDING_ORDER: Comparator<PartyApplication> = compareBy<PartyApplication>({ it.appliedAt }, { it.id })
        val REAPPLY_COOLDOWN: Duration = Duration.ofHours(24)
    }
}
```
### plan/PlanService.kt

```kotlin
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

        val markers = MarkerFactory.build(plan, request.markers, travelDestinationResolver)

        markerRepository.saveAll(markers)

        if (idempotencyKey != null) {
            val requestHash = idempotencyKeyService.hashRequest(request)
            idempotencyKeyService.record(IdempotencyScope.CREATE_PLAN, user, idempotencyKey, plan.uuid, requestHash)
        }

        log.info("New plan created: uuid=${plan.uuid} markers=${markers.size}")

        return CreatePlanResponse.of(plan, regionCatalog.response(plan.regionCode), markers)
    }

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

        partyRepository.detachPlan(plan)
        postRepository.detachPlan(plan, PartyProgressStatus.COMPLETED)

        markerRepository.deleteAllByPlan(plan)
        planRepository.delete(plan)
        log.info("Plan deleted: uuid=$planUuid")
    }
}
```
### post/PostController.kt

```kotlin
package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.post.dto.CreatePostRequest
import com.dogGetDrunk.meetjyou.post.dto.CreatePostResponse
import com.dogGetDrunk.meetjyou.post.dto.GetPostResponse
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostRequest
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostResponse
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostStatusRequest
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostStatusResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springdoc.core.annotations.ParameterObject
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.data.web.PageableDefault
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import com.dogGetDrunk.meetjyou.config.RestControllerV1
import org.springframework.web.bind.annotation.RequestMapping
import java.util.UUID

internal const val POST_LIST_MARKERS_NOTE = "목록의 plan.markers는 항상 빈 배열입니다(마커는 모집글 단건 조회와 파티 계획서 조회에서)."

@RestControllerV1
@RequestMapping("/posts")
@Tag(name = "모집글 API", description = "모집글 생성, 조회, 수정, 삭제 등의 기능을 제공합니다.")
class PostController(
    private val postService: PostService,
) {

    @Operation(summary = "모집글 생성", description = "새로운 모집글을 생성합니다.")
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "201",
                description = "모집글 생성 성공",
                content = [Content(schema = Schema(implementation = CreatePostResponse::class))]
            ),
            ApiResponse(
                responseCode = "400",
                description = "잘못된 요청 형식",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            ),
            ApiResponse(
                responseCode = "404",
                description = "작성자 ID에 해당하는 유저를 찾을 수 없음",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            )
        ]
    )
    @PostMapping
    fun createPost(
        @Valid @RequestBody createPostRequest: CreatePostRequest,
        @RequestHeader("Idempotency-Key", required = false) idempotencyKey: String?,
    ): CreatePostResponse =
        try {
            postService.createPost(createPostRequest, idempotencyKey)
        } catch (e: DataIntegrityViolationException) {
            val key = idempotencyKey ?: throw e
            postService.resolveAfterConflict(createPostRequest, key) ?: throw e
        }

    @Operation(
        summary = "모든 모집글 조회하기",
        description = "등록된 모든 모집글을 페이지네이션하여 조회합니다. $POST_LIST_MARKERS_NOTE",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "모든 모집글 조회 성공",
                content = [Content(schema = Schema(implementation = GetPostResponse::class))]
            )
        ]
    )
    @GetMapping
    fun getAllPosts(
        @ParameterObject
        @PageableDefault(size = 10, sort = ["createdAt"], direction = Sort.Direction.DESC)
        pageable: Pageable
    ): Page<GetPostResponse> {
        return postService.getAllPosts(pageable)
    }

    @Operation(
        summary = "파티장 기준 모집글 조회",
        description = "특정 사용자가 현재 파티장인 파티의 모집글 목록을 조회합니다. 모집글은 작성자가 아니라 파티 소유입니다. $POST_LIST_MARKERS_NOTE",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "작성자 모집글 조회 성공",
                content = [Content(schema = Schema(implementation = GetPostResponse::class))]
            ),
            ApiResponse(
                responseCode = "404",
                description = "작성자 ID에 해당하는 유저를 찾을 수 없음",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            )
        ]
    )
    @GetMapping("/author/{authorUuid}")
    fun getPostsByAuthorId(
        @PathVariable authorUuid: UUID,
        @ParameterObject
        @PageableDefault(size = 10, sort = ["createdAt"], direction = Sort.Direction.DESC)
        pageable: Pageable
    ): Page<GetPostResponse> {
        return postService.getPostsByHostUuid(authorUuid, pageable)
    }

    @Operation(summary = "모집글 단건 조회", description = "uuid를 통해 특정 모집글을 조회합니다.")
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "모집글 조회 성공",
                content = [Content(schema = Schema(implementation = GetPostResponse::class))]
            ),
            ApiResponse(
                responseCode = "404",
                description = "해당 postId를 찾을 수 없음",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            )
        ]
    )
    @GetMapping("/{postUuid}")
    fun getPostByUuid(@PathVariable postUuid: UUID): GetPostResponse {
        return postService.getPostByUuid(postUuid)
    }

    @Operation(summary = "모집글 수정", description = "기존 모집글을 수정합니다.")
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "모집글 수정 성공",
                content = [Content(schema = Schema(implementation = UpdatePostResponse::class))]
            ),
            ApiResponse(
                responseCode = "400",
                description = "잘못된 요청 형식",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            ),
            ApiResponse(
                responseCode = "404",
                description = "postId 또는 authorId를 찾을 수 없음",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            )
        ]
    )
    @PutMapping("/{postUuid}")
    fun updatePost(
        @PathVariable postUuid: UUID,
        @Valid @RequestBody updatePostRequest: UpdatePostRequest
    ): UpdatePostResponse {
        return postService.updatePost(postUuid, updatePostRequest)
    }

    @Operation(
        summary = "모집글 모집 상태 변경",
        description = "모집글의 모집 상태(RECRUITING / RECRUITMENT_COMPLETED)를 변경합니다. 현재 파티장만 변경할 수 있습니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "상태 변경 성공",
                content = [Content(schema = Schema(implementation = UpdatePostStatusResponse::class))]
            ),
            ApiResponse(
                responseCode = "400",
                description = "잘못된 요청 형식",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            ),
            ApiResponse(
                responseCode = "403",
                description = "작성자가 아닌 사용자의 요청",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            ),
            ApiResponse(
                responseCode = "404",
                description = "postUuid에 해당하는 모집글을 찾을 수 없음",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            )
        ]
    )
    @PatchMapping("/{postUuid}/status")
    fun updatePostStatus(
        @PathVariable postUuid: UUID,
        @Valid @RequestBody request: UpdatePostStatusRequest,
    ): UpdatePostStatusResponse {
        return postService.updatePostStatus(postUuid, request)
    }

    @Operation(summary = "모집글 삭제", description = "uuid를 통해 모집글을 삭제합니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "204", description = "모집글 삭제 성공"),
            ApiResponse(
                responseCode = "404",
                description = "postId를 찾을 수 없음",
                content = [Content(schema = Schema(implementation = ErrorResponse::class))]
            )
        ]
    )
    @DeleteMapping("/{postUuid}")
    fun deletePost(@PathVariable postUuid: UUID) {
        postService.deletePost(postUuid)
    }
}
```
### post/PostReadTransaction.kt

```kotlin
package com.dogGetDrunk.meetjyou.post

import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

@Component
class PostReadTransaction {
    @Transactional(readOnly = true)
    fun <T> run(block: () -> T): T = block()
}
```
### post/view/PostViewService.kt

```kotlin
package com.dogGetDrunk.meetjyou.post.view

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.temporal.ChronoUnit

@Service
class PostViewService(
    private val postViewCountRepository: PostViewCountRepository,
    private val postViewLogRepository: PostViewLogRepository,
) {
    private val log = LoggerFactory.getLogger(PostViewService::class.java)

    @Transactional
    fun incrementIfEligible(postId: Long, userId: Long) {
        val tenMinutesAgo = Instant.now().minus(10, ChronoUnit.MINUTES)
        val existingLog = postViewLogRepository.findById(PostViewLogId(userId, postId))

        if (existingLog.isPresent && existingLog.get().viewedAt.isAfter(tenMinutesAgo)) {
            return
        }

        postViewLogRepository.upsertViewedAt(userId, postId, Instant.now())
        postViewCountRepository.upsertIncrement(postId)
        log.debug("View count incremented. postId={}, userId={}", postId, userId)
    }

    @Transactional(readOnly = true)
    fun getViewCount(postId: Long): Long {
        return postViewCountRepository.findById(postId).map { it.views }.orElse(0L)
    }

    @Transactional(readOnly = true)
    fun getViewCounts(postIds: List<Long>): Map<Long, Long> {
        return postViewCountRepository.findAllByPostIdIn(postIds).associate { it.postId to it.views }
    }

    @Scheduled(fixedDelay = 600_000L)
    fun cleanupOldViewLogs() {
        val cutoff = Instant.now().minus(10, ChronoUnit.MINUTES)
        var total = 0
        do {
            val deleted = postViewLogRepository.deleteOldLogs(cutoff, CLEANUP_BATCH_SIZE)
            total += deleted
        } while (deleted == CLEANUP_BATCH_SIZE)
        log.debug("Cleaned up {} post_view_logs older than {}", total, cutoff)
    }

    private companion object {
        const val CLEANUP_BATCH_SIZE = 1000
    }
}
```

