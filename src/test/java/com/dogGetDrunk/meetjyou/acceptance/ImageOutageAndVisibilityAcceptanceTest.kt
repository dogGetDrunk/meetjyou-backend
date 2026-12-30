package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.ErrorResponse
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.support.CompanionExitSeeder
import com.dogGetDrunk.meetjyou.image.ImageTarget
import com.dogGetDrunk.meetjyou.image.cleanup.DeletedImageCleanupListener
import com.dogGetDrunk.meetjyou.image.cleanup.DeletedImageOwnersEvent
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.model.BmcException
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.model.PreauthenticatedRequest
import com.oracle.bmc.objectstorage.requests.CreatePreauthenticatedRequestRequest
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.responses.CreatePreauthenticatedRequestResponse
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import com.oracle.bmc.workrequests.WorkRequestClient
import com.zaxxer.hikari.HikariDataSource
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import jakarta.persistence.EntityManagerFactory
import org.hibernate.SessionFactory
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.web.client.RestTemplateBuilder
import org.springframework.context.ApplicationContext
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.util.Collections
import java.util.UUID
import java.util.function.Supplier
import javax.sql.DataSource

/**
 * AC15..AC24: post image download visibility, bulk bounds/query counts, zero held connections during
 * OCI calls, legacy party uploads, delete failure handling (503 + alert + flag retained + retry),
 * and multi-post cleanup resilience.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.jpa.properties.hibernate.generate_statistics=true"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
    DiscordAlertService::class,
)
class ImageOutageAndVisibilityAcceptanceTest : BehaviorSpec() {
    @LocalServerPort private var port: Int = 0
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwtProvider: JwtProvider
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var postRepository: PostRepository
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var dataSource: DataSource
    @Autowired private lateinit var entityManagerFactory: EntityManagerFactory
    @Autowired private lateinit var objectMapper: ObjectMapper
    @Autowired private lateinit var objectStorage: ObjectStorageClient
    @Autowired private lateinit var discordAlertService: DiscordAlertService
    @Autowired private lateinit var listener: DeletedImageCleanupListener
    @Autowired private lateinit var publisher: ApplicationEventPublisher
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private data class ParCall(
        val objectName: String,
        val transactionActive: Boolean,
        val activeConnections: Int,
    )

    private val parCalls: MutableList<ParCall> = Collections.synchronizedList(mutableListOf())
    private val deleteCalls: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val seeder by lazy { CompanionExitSeeder(context) }
    private val pool by lazy { dataSource.unwrap(HikariDataSource::class.java) }
    private val stats by lazy { entityManagerFactory.unwrap(SessionFactory::class.java).statistics }

    // Avoid Apache HttpClient 5's automatic retry on HTTP 503 so each call hits the server once.
    private val noRetryRest by lazy {
        val factory = SimpleClientHttpRequestFactory()
        TestRestTemplate(
            RestTemplateBuilder()
                .rootUri("http://localhost:$port")
                .requestFactory(Supplier { factory }),
        ).also {
            it.restTemplate.requestFactory = factory
            it.restTemplate.messageConverters = rest.restTemplate.messageConverters
            it.restTemplate.errorHandler = rest.restTemplate.errorHandler
        }
    }

    private fun stubPar() {
        Mockito.doAnswer { invocation ->
            val req = invocation.getArgument<CreatePreauthenticatedRequestRequest>(0)
            parCalls += ParCall(
                req.createPreauthenticatedRequestDetails.objectName,
                TransactionSynchronizationManager.isActualTransactionActive(),
                pool.hikariPoolMXBean.activeConnections,
            )
            val par = PreauthenticatedRequest.builder().accessUri("/p/${UUID.randomUUID()}").build()
            CreatePreauthenticatedRequestResponse.builder().preauthenticatedRequest(par).build()
        }.`when`(objectStorage).createPreauthenticatedRequest(ArgumentMatchers.any())
    }

    private fun stubDelete(failures: Set<String> = emptySet(), absent: Set<String> = emptySet()) {
        Mockito.doAnswer { invocation ->
            val name = invocation.getArgument<DeleteObjectRequest>(0).objectName
            deleteCalls += name
            when (name) {
                in failures -> throw BmcException(OCI_SERVER_ERROR, "Internal error", "InternalError", "req")
                in absent -> throw BmcException(OCI_NOT_FOUND, "Not found", "ObjectNotFound", "req")
                else -> DeleteObjectResponse.builder().build()
            }
        }.`when`(objectStorage).deleteObject(ArgumentMatchers.any())
    }

    private fun call(
        user: User,
        method: HttpMethod,
        path: String,
        body: Any? = null,
    ): ResponseEntity<String> {
        val headers = HttpHeaders().apply {
            setBearerAuth(jwtProvider.generateAccessToken(user.uuid, user.role))
            if (body != null) contentType = MediaType.APPLICATION_JSON
        }
        return noRetryRest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
    }

    private fun visiblePost(host: User, isPublic: Boolean = true): Post {
        val party = seeder.party(joinedCount = 1)
        seeder.member(party, host, CompanionRole.HOST, MemberStatus.JOINED)
        val post = seeder.post(party, host)
        if (!isPublic) {
            post.isPublic = false
            return postRepository.saveAndFlush(post)
        }
        return post
    }

    private fun hiddenDraft(host: User): Post {
        val party = seeder.party(joinedCount = 1)
        seeder.member(party, host, CompanionRole.HOST, MemberStatus.JOINED)
        return party
    }

    private fun profileUserWithPhoto(): User {
        val user = seeder.user()
        user.hasProfileImage = true
        return userRepository.saveAndFlush(user)
    }

    private fun imagePath(family: String, post: Post): String =
        if (family == "post") "/posts/${post.uuid}/img" else "/parties/${post.legacyPartyUuid}/img"

    private fun ResponseEntity<String>.errorCode(): String =
        objectMapper.readValue(body, ErrorResponse::class.java).errorCode

    private fun ResponseEntity<String>.pars(): List<ParResponse?> =
        objectMapper.readValue(body, object : TypeReference<List<ParResponse?>>() {})

    private fun alertStatuses(): List<Int> =
        Mockito.mockingDetails(discordAlertService).invocations
            .filter { it.method.name == SEND_ALERT_METHOD }
            .map { it.arguments[STATUS_ARG_INDEX] as Int }

    private fun warmAuthCache(user: User) {
        call(user, HttpMethod.GET, "/users/me/notification-settings").statusCode shouldBe HttpStatus.OK
    }

    private fun assertOriginalDownloadOk(host: User, uuid: UUID) {
        val res = call(host, HttpMethod.POST, "/posts/$uuid/img/original/par/download")
        res.statusCode shouldBe HttpStatus.OK
        objectMapper.readValue(res.body, ParResponse::class.java).url.shouldNotBeBlank()
    }

    private fun registerDownloadVisibilityCases() {
        given("AC15..AC16 모집글 원본 다운로드 주소를 요청할 때") {
            then("AC15 공개·비공개·이미지 삭제된 모집글은 모두 200과 주소를 반환한다") {
                val host = seeder.user()
                val publicPost = visiblePost(host, isPublic = true)
                val privatePost = visiblePost(host, isPublic = false)
                val deletedImagePost = visiblePost(host, isPublic = true)
                call(host, HttpMethod.DELETE, "/posts/${deletedImagePost.uuid}/img").statusCode shouldBe
                    HttpStatus.NO_CONTENT
                listOf(publicPost.uuid, privatePost.uuid, deletedImagePost.uuid).forEach {
                    assertOriginalDownloadOk(host, it)
                }
            }
            then("AC16 없는 모집글과 숨은 초안은 404 POST_NOT_FOUND이고 저장소를 부르지 않는다") {
                val host = seeder.user()
                val hidden = hiddenDraft(host)
                listOf(UUID.randomUUID(), hidden.uuid).forEach { uuid ->
                    val res = call(host, HttpMethod.POST, "/posts/$uuid/img/original/par/download")
                    res.statusCode shouldBe HttpStatus.NOT_FOUND
                    res.errorCode() shouldBe ErrorCode.POST_NOT_FOUND.name
                }
                parCalls.shouldBeEmpty()
            }
        }
    }

    private fun registerBulkMixedCases() {
        given("AC17 모집글 썸네일 묶음 다운로드를 요청할 때") {
            then("AC17 섞인 요청과 중복 uuid의 길이·순서를 지키고 없는·숨은 글만 null이며 저장소를 부르지 않는다") {
                val host = seeder.user()
                val publicPost = visiblePost(host, isPublic = true)
                val privatePost = visiblePost(host, isPublic = false)
                val hidden = hiddenDraft(host)
                val missing = UUID.randomUUID()
                val requestUuids = listOf(
                    publicPost.uuid, missing, hidden.uuid, privatePost.uuid, publicPost.uuid, hidden.uuid,
                )

                val res = call(host, HttpMethod.POST, BULK_THUMBNAIL_PATH, mapOf("uuid" to requestUuids))

                res.statusCode shouldBe HttpStatus.OK
                res.pars().map { it != null } shouldContainExactly listOf(true, false, false, true, true, false)
                parCalls.map { it.objectName }.toSet() shouldBe setOf(
                    ImageTarget.POST_THUMBNAIL.toObjectName(publicPost.uuid),
                    ImageTarget.POST_THUMBNAIL.toObjectName(privatePost.uuid),
                )
            }
        }
    }

    private fun registerBulkBoundaryCases() {
        given("AC18 모집글 썸네일 묶음 개수 경계값에서") {
            then("AC18 1개·50개·전부 볼 수 없음은 200이고 DB 조회 1회, 0개·51개는 400이고 DB 조회 0회다") {
                val host = seeder.user()
                val posts50 = (1..BULK_MAX_SIZE).map { visiblePost(host) }
                val hidden = hiddenDraft(host)
                warmAuthCache(host)

                assertBulkBoundary(host, listOf(posts50.first().uuid), HttpStatus.OK, 1L, listOf(true))
                assertBulkBoundary(host, posts50.map { it.uuid }, HttpStatus.OK, 1L, List(BULK_MAX_SIZE) { true })
                parCalls.clear()
                val nonVisible = listOf(hidden.uuid, UUID.randomUUID())
                assertBulkBoundary(host, nonVisible, HttpStatus.OK, 1L, listOf(false, false))
                parCalls.shouldBeEmpty()
                assertBulkError(host, emptyList())
                assertBulkError(host, List(BULK_OVER_MAX_SIZE) { UUID.randomUUID() })
            }
        }
    }

    private fun assertBulkBoundary(
        user: User,
        uuids: List<UUID>,
        expectedStatus: HttpStatus,
        expectedQueries: Long,
        expectedPresent: List<Boolean>,
    ) {
        stats.clear()
        val res = call(user, HttpMethod.POST, BULK_THUMBNAIL_PATH, mapOf("uuid" to uuids))
        val queries = stats.prepareStatementCount
        res.statusCode shouldBe expectedStatus
        queries shouldBe expectedQueries
        res.pars().map { it != null } shouldContainExactly expectedPresent
    }

    private fun assertBulkError(user: User, uuids: List<UUID>) {
        stats.clear()
        val res = call(user, HttpMethod.POST, BULK_THUMBNAIL_PATH, mapOf("uuid" to uuids))
        val queries = stats.prepareStatementCount
        res.statusCode shouldBe HttpStatus.BAD_REQUEST
        res.errorCode() shouldBe ErrorCode.INVALID_INPUT_VALUE.name
        queries shouldBe 0L
        parCalls.shouldBeEmpty()
    }

    private fun registerConnectionCases() {
        given("AC19 모집글 다운로드 주소 발급 중") {
            then("AC19 단건과 묶음 모두 OCI 호출 동안 트랜잭션과 DB 연결이 0개다") {
                val host = seeder.user()
                val single = visiblePost(host)
                val bulk = visiblePost(host)
                call(host, HttpMethod.POST, "/posts/${single.uuid}/img/original/par/download").statusCode shouldBe
                    HttpStatus.OK
                call(host, HttpMethod.POST, BULK_THUMBNAIL_PATH, mapOf("uuid" to listOf(bulk.uuid))).statusCode shouldBe
                    HttpStatus.OK

                parCalls shouldHaveSize 2
                parCalls.forEach {
                    it.transactionActive shouldBe false
                    it.activeConnections shouldBe 0
                }
            }
        }
    }

    private fun registerLegacyUploadCase() {
        given("AC20 숨은 초안에 옛 파티 경로로 업로드 주소를 요청하면") {
            then("AC20 200과 업로드 PAR 2개를 반환한다") {
                val host = seeder.user()
                val hidden = hiddenDraft(host)
                val res = call(host, HttpMethod.POST, "/parties/${hidden.legacyPartyUuid}/img/par/upload")
                res.statusCode shouldBe HttpStatus.OK
                res.pars() shouldHaveSize 2
            }
        }
    }

    private fun assertProfileDeleteFailure(mode: String) {
        val user = profileUserWithPhoto()
        val original = ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(user.uuid)
        val thumbnail = ImageTarget.USER_PROFILE_THUMBNAIL.toObjectName(user.uuid)
        stubDelete(failures = failingObjects(mode, original, thumbnail))

        val res = call(user, HttpMethod.DELETE, "/users/me/img/profile")

        res.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
        res.errorCode() shouldBe ErrorCode.IMAGE_STORAGE_UNAVAILABLE.name
        alertStatuses() shouldContainExactly listOf(HttpStatus.SERVICE_UNAVAILABLE.value())
        deleteCalls shouldContainExactlyInAnyOrder listOf(original, thumbnail)
        userRepository.findByUuid(user.uuid).shouldNotBeNull().hasProfileImage shouldBe true
    }

    private fun registerProfileDeleteFailureCases() {
        given("AC21 프로필 사진 삭제 중 저장소 실패") {
            listOf("original", "thumbnail", "both").forEach { mode ->
                `when`("$mode 삭제가 실패하면") {
                    then("AC21 503 IMAGE_STORAGE_UNAVAILABLE·알림 1건·양쪽 모두 시도·플래그 유지다") {
                        assertProfileDeleteFailure(mode)
                    }
                }
            }
        }
    }

    private fun registerProfileDeleteRetryCases() {
        given("AC22 프로필 사진 삭제 실패 뒤 복구") {
            `when`("실패 뒤 저장소가 돌아와(이미 없는 404 포함) 다시 삭제하면") {
                then("AC22 204를 반환하고 사진 표시가 꺼진다") {
                    val user = profileUserWithPhoto()
                    val original = ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(user.uuid)
                    stubDelete(failures = setOf(original))
                    call(user, HttpMethod.DELETE, "/users/me/img/profile").statusCode shouldBe
                        HttpStatus.SERVICE_UNAVAILABLE
                    userRepository.findByUuid(user.uuid).shouldNotBeNull().hasProfileImage shouldBe true

                    Mockito.reset(discordAlertService)
                    deleteCalls.clear()
                    stubDelete(absent = setOf(original))

                    val retry = call(user, HttpMethod.DELETE, "/users/me/img/profile")
                    retry.statusCode shouldBe HttpStatus.NO_CONTENT
                    userRepository.findByUuid(user.uuid).shouldNotBeNull().hasProfileImage shouldBe false
                    alertStatuses().shouldBeEmpty()
                }
            }
        }
    }

    private fun assertPostDeleteFailure(family: String, mode: String) {
        val host = seeder.user()
        val post = visiblePost(host)
        val original = ImageTarget.POST_ORIGINAL.toObjectName(post.uuid)
        val thumbnail = ImageTarget.POST_THUMBNAIL.toObjectName(post.uuid)
        stubDelete(failures = failingObjects(mode, original, thumbnail))

        val res = call(host, HttpMethod.DELETE, imagePath(family, post))

        res.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
        res.errorCode() shouldBe ErrorCode.IMAGE_STORAGE_UNAVAILABLE.name
        alertStatuses() shouldContainExactly listOf(HttpStatus.SERVICE_UNAVAILABLE.value())
        deleteCalls shouldContainExactlyInAnyOrder listOf(original, thumbnail)
    }

    private fun registerPostAndPartyDeleteFailureCases() {
        given("AC23 모집글 및 옛 파티 이미지 삭제 중 실패") {
            listOf("post", "party").forEach { family ->
                listOf("original", "thumbnail", "both").forEach { mode ->
                    `when`("$family 경로에서 $mode 삭제가 실패하면") {
                        then("AC23 503 IMAGE_STORAGE_UNAVAILABLE·알림 1건·양쪽 모두 시도한다") {
                            assertPostDeleteFailure(family, mode)
                        }
                    }
                }
            }
        }
    }

    private fun registerPostAndPartyDeleteSuccessCases() {
        given("AC23 모집글 및 옛 파티 이미지 삭제 성공") {
            listOf("post", "party").forEach { family ->
                `when`("$family 경로에서 성공하거나 이미 없는 파일이면") {
                    then("AC23 204를 반환한다") {
                        val host = seeder.user()
                        val post = visiblePost(host)
                        stubDelete(absent = setOf(ImageTarget.POST_ORIGINAL.toObjectName(post.uuid)))
                        call(host, HttpMethod.DELETE, imagePath(family, post)).statusCode shouldBe
                            HttpStatus.NO_CONTENT
                    }
                }
            }
        }
    }

    private fun registerCleanupResilienceCases() {
        given("AC24 여러 모집글이 삭제된 뒤 이미지 정리에서") {
            then("AC24 첫 모집글 파일 삭제가 실패해도 나머지 모집글 파일을 계속 지운다") {
                val first = UUID.randomUUID()
                val second = UUID.randomUUID()
                val firstObjects = setOf(
                    ImageTarget.POST_ORIGINAL.toObjectName(first),
                    ImageTarget.POST_THUMBNAIL.toObjectName(first),
                )
                val secondObjects = listOf(
                    ImageTarget.POST_ORIGINAL.toObjectName(second),
                    ImageTarget.POST_THUMBNAIL.toObjectName(second),
                )
                stubDelete(failures = firstObjects)

                TransactionTemplate(transactionManager).executeWithoutResult {
                    publisher.publishEvent(DeletedImageOwnersEvent(linkedSetOf(first, second)))
                }

                listener.awaitIdle(Duration.ofSeconds(CLEANUP_WAIT_SECONDS)) shouldBe true
                deleteCalls shouldContainExactlyInAnyOrder (firstObjects + secondObjects)
            }
        }
    }

    private fun failingObjects(mode: String, original: String, thumbnail: String): Set<String> = when (mode) {
        "original" -> setOf(original)
        "thumbnail" -> setOf(thumbnail)
        else -> setOf(original, thumbnail)
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            parCalls.clear()
            deleteCalls.clear()
            Mockito.reset(discordAlertService)
            stubPar()
            stubDelete()
        }

        afterEach { listener.awaitIdle(Duration.ofSeconds(CLEANUP_WAIT_SECONDS)) }

        registerDownloadVisibilityCases()
        registerBulkMixedCases()
        registerBulkBoundaryCases()
        registerConnectionCases()
        registerLegacyUploadCase()
        registerProfileDeleteFailureCases()
        registerProfileDeleteRetryCases()
        registerPostAndPartyDeleteFailureCases()
        registerPostAndPartyDeleteSuccessCases()
        registerCleanupResilienceCases()
    }

    private companion object {
        const val BULK_THUMBNAIL_PATH = "/posts/img/thumbnail/par/download"
        const val BULK_MAX_SIZE = 50
        const val BULK_OVER_MAX_SIZE = 51
        const val OCI_SERVER_ERROR = 500
        const val OCI_NOT_FOUND = 404
        const val CLEANUP_WAIT_SECONDS = 10L
        const val SEND_ALERT_METHOD = "sendAlert"
        const val STATUS_ARG_INDEX = 1
    }
}
