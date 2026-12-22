package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.companion.Party
import com.dogGetDrunk.meetjyou.companion.PartyRepository
import com.dogGetDrunk.meetjyou.post.dto.CreatePostRequest
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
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
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * AT-002-3: two posts for one party at once, without an Idempotency-Key. One is saved, the other is
 * a 409 (the existence check under the party lock, or uk_post_party behind it), never a 500.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class PostPerPartyUniqueIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var restTemplate: TestRestTemplate
    @Autowired private lateinit var jwtProvider: JwtProvider
    @Autowired private lateinit var objectMapper: ObjectMapper
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var parties: PartyRepository
    @Autowired private lateinit var memberships: CompanionMemberRepository
    @Autowired private lateinit var rooms: ChatRoomRepository
    @Autowired private lateinit var posts: PostRepository
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    @Value("\${local.server.port}")
    private var port: Int = 0

    private val seeded = mutableListOf<Pair<User, UUID>>()

    private fun seed(): Pair<User, UUID> = TransactionTemplate(transactionManager).execute {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        val host = users.save(
            User(email = "$tag@example.com", nickname = "u$tag", authProvider = AuthProvider.KAKAO, externalId = tag),
        )
        val now = Instant.now()
        val party = parties.save(Party(now.plusSeconds(HOUR), now.plusSeconds(2 * HOUR), "Seoul", 1, CAPACITY, "Trip"))
        memberships.save(CompanionMember(party, host, CompanionRole.HOST))
        rooms.save(ChatRoom(party = party))
        host to party.uuid
    }?.also { seeded.add(it) } ?: error("seed failed")

    private fun send(host: User, request: CreatePostRequest): Pair<HttpStatus, String?> {
        val headers = HttpHeaders().apply {
            contentType = MediaType.APPLICATION_JSON
            setBearerAuth(jwtProvider.generateAccessToken(host.uuid, Role.USER))
        }
        val url = "http://localhost:$port/api/v1/posts"
        val response = restTemplate.postForEntity(url, HttpEntity(request, headers), String::class.java)
        val errorCode = objectMapper.readTree(response.body ?: "{}")["errorCode"]?.asText()
        return HttpStatus.valueOf(response.statusCode.value()) to errorCode
    }

    init {
        extensions(SpringExtension())
        // Only this test's rows: the context's H2 is shared with tests that leave comp_preference rows.
        afterEach {
            seeded.forEach { (host, partyUuid) ->
                TransactionTemplate(transactionManager).executeWithoutResult {
                    posts.findUuidByPartyUuid(partyUuid)?.let { uuid -> posts.findByUuid(uuid)?.let(posts::delete) }
                    memberships.findByParty_UuidAndUser_Uuid(partyUuid, host.uuid)?.let(memberships::delete)
                    rooms.findByParty_Uuid(partyUuid)?.let(rooms::delete)
                    parties.findByUuid(partyUuid)?.let(parties::delete)
                    users.findByUuid(host.uuid)?.let(users::delete)
                }
            }
            seeded.clear()
        }

        given("한 파티에 모집글 두 개를 키 없이 동시에 쓰면") {
            `when`("두 요청이 같은 시작 신호로 들어오면") {
                then("하나만 저장되고 다른 하나는 409 PARTY_POST_ALREADY_EXISTS다") {
                    val (host, partyUuid) = seed()
                    val before = posts.count()
                    val latch = CountDownLatch(2)
                    val executor = Executors.newFixedThreadPool(2)
                    val results = listOf("A", "B").map { title ->
                        executor.submit<Pair<HttpStatus, String?>> {
                            latch.countDown()
                            latch.await(TIMEOUT, TimeUnit.SECONDS)
                            send(host, CreatePostRequest(partyUuid, title, "content", false, companionSpec = null))
                        }
                    }.map { it.get(TIMEOUT, TimeUnit.SECONDS) }
                    executor.shutdown()

                    results.map { it.first } shouldContainExactlyInAnyOrder listOf(HttpStatus.OK, HttpStatus.CONFLICT)
                    results.first { it.first == HttpStatus.CONFLICT }.second shouldBe "PARTY_POST_ALREADY_EXISTS"
                    posts.count() shouldBe before + 1
                }
            }
        }
    }

    private companion object {
        const val TAG_LENGTH = 8
        const val CAPACITY = 4
        const val HOUR = 3600L
        const val TIMEOUT = 10L
    }
}
