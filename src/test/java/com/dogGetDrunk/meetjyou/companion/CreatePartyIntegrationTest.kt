package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyRepository
import com.dogGetDrunk.meetjyou.companion.dto.CreatePartyRequest
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * AT-001-1 AT-001-2 AT-001-3 AT-002-5 through the real HTTP chain and H2: the rows a party create
 * leaves (and doesn't), the same-key race resolved by the controller, and a post without a party.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CreatePartyIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var restTemplate: TestRestTemplate
    @Autowired private lateinit var jwtProvider: JwtProvider
    @Autowired private lateinit var objectMapper: ObjectMapper
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var parties: PostRepository
    @Autowired private lateinit var memberships: CompanionMemberRepository
    @Autowired private lateinit var rooms: ChatRoomRepository
    @Autowired private lateinit var posts: PostRepository
    @Autowired private lateinit var plans: PlanRepository
    @Autowired private lateinit var keys: IdempotencyKeyRepository

    @Value("\${local.server.port}")
    private var port: Int = 0

    private data class Counts(val parties: Long, val memberships: Long, val rooms: Long, val posts: Long)

    private data class Result(val status: HttpStatus, val json: JsonNode)

    private fun counts() =
        Counts(parties.count(), memberships.count(), rooms.count(), posts.findAll().count { !it.hidden }.toLong())

    private fun user(): User {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        return users.save(
            User(email = "$tag@example.com", nickname = "p$tag", authProvider = AuthProvider.KAKAO, externalId = tag),
        )
    }

    private fun request(planUuid: UUID? = null): CreatePartyRequest {
        val start = Instant.now().plusSeconds(HOUR)
        return CreatePartyRequest(
            name = "Trip", capacity = CAPACITY, itinStart = start, itinFinish = start.plusSeconds(HOUR),
            location = "Seoul", planUuid = planUuid,
        )
    }

    private fun send(path: String, body: Any, user: User, key: String? = null): Result {
        val headers = HttpHeaders().apply {
            contentType = MediaType.APPLICATION_JSON
            setBearerAuth(jwtProvider.generateAccessToken(user.uuid, Role.USER))
            key?.let { set(IDEMPOTENCY_HEADER, it) }
        }
        val url = "http://localhost:$port/api/v1$path"
        val response = restTemplate.postForEntity(url, HttpEntity(body, headers), String::class.java)
        val json = objectMapper.readTree(response.body ?: EMPTY_JSON)
        return Result(HttpStatus.valueOf(response.statusCode.value()), json)
    }

    private fun cleanup() {
        keys.deleteAll()
        memberships.deleteAll()
        rooms.deleteAll()
        parties.deleteAll()
        plans.deleteAll()
        users.deleteAll()
    }

    init {
        extensions(SpringExtension())
        afterEach { cleanup() }

        given("AT-001-1 정상 파티 생성 요청") {
            `when`("POST /parties를 부르면") {
                then("201, 파티 1행(joined=1), HOST JOINED 멤버십 1행, 채팅방 1행, 모집글 0행") {
                    val host = user()
                    val before = counts()

                    val result = send("/parties", request(), host)

                    result.status shouldBe HttpStatus.CREATED
                    result.json["chatRoom"].isNull shouldBe false
                    counts() shouldBe Counts(before.parties + 1, before.memberships + 1, before.rooms + 1, before.posts)
                    val partyUuid = UUID.fromString(result.json["uuid"].asText())
                    parties.findByLegacyPartyUuid(partyUuid)?.joined shouldBe 1
                    val membership = memberships.findByPostLegacyPartyUuidAndUserUuid(partyUuid, host.uuid)
                    membership?.role shouldBe CompanionRole.HOST
                    membership?.memberStatus shouldBe MemberStatus.JOINED
                }
            }
        }

        given("AT-001-2 다른 사람 소유 계획서로 만들면") {
            `when`("POST /parties를 부르면") {
                then("403이고 아무 행도 생기지 않는다") {
                    val host = user()
                    val start = Instant.now().plusSeconds(HOUR)
                    val othersPlan = plans.save(
                        Plan("Plan", start, start.plusSeconds(HOUR), "Seoul", 0.0, 0.0, owner = user()),
                    )
                    val before = counts()

                    send("/parties", request(othersPlan.uuid), host).status shouldBe HttpStatus.FORBIDDEN

                    counts() shouldBe before
                }
            }
        }

        given("AT-001-3 같은 키와 같은 본문으로 두 요청이 동시에 오면") {
            `when`("둘 다 생성 경로에 들어가도") {
                then("파티는 1개만 생기고 둘 다 같은 uuid로 201을 받는다") {
                    val host = user()
                    val body = request()
                    val key = "party-key-${System.nanoTime()}"
                    val before = counts()
                    val latch = CountDownLatch(2)
                    val executor = Executors.newFixedThreadPool(2)
                    val results = List(2) {
                        executor.submit<Result> {
                            latch.countDown()
                            latch.await(TIMEOUT, TimeUnit.SECONDS)
                            send("/parties", body, host, key)
                        }
                    }.map { it.get(TIMEOUT, TimeUnit.SECONDS) }
                    executor.shutdown()

                    results.map { it.status } shouldBe listOf(HttpStatus.CREATED, HttpStatus.CREATED)
                    results.map { it.json["uuid"].asText() }.distinct().size shouldBe 1
                    counts().parties shouldBe before.parties + 1
                }
            }
        }

        given("AT-002-5 partyUuid 없는 모집글 생성 요청") {
            `when`("POST /posts를 부르면") {
                then("400이고 아무 행도 생기지 않는다") {
                    val host = user()
                    val before = counts()
                    val body = mapOf("title" to "Trip", "content" to "content", "isInstant" to false)

                    send("/posts", body, host).status shouldBe HttpStatus.BAD_REQUEST

                    counts() shouldBe before
                }
            }
        }
    }

    private companion object {
        const val TAG_LENGTH = 8
        const val CAPACITY = 4
        const val HOUR = 3600L
        const val TIMEOUT = 10L
        const val IDEMPOTENCY_HEADER = "Idempotency-Key"
        const val EMPTY_JSON = "{}"
    }
}
