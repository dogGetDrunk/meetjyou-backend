package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyRepository
import com.dogGetDrunk.meetjyou.companion.PartyRepository
import com.dogGetDrunk.meetjyou.post.dto.CreatePostRequest
import com.dogGetDrunk.meetjyou.post.dto.CreatePostResponse
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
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
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import java.time.Instant
import java.util.UUID
import com.dogGetDrunk.meetjyou.companion.dto.CreatePartyRequest
import com.dogGetDrunk.meetjyou.companion.dto.CreatePartyResponse
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostRequest
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole

/**
 * Post responses embed the representative summary (#194) through the real HTTP chain and H2: the
 * party's current host, not the post's writer. A withdrawn host is masked from the withdrawal request on.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class PostAuthorSummaryIntegrationTest : BehaviorSpec() {

    @Autowired
    private lateinit var restTemplate: TestRestTemplate

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Autowired
    private lateinit var jwtProvider: JwtProvider

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var partyRepository: PartyRepository

    @Autowired
    private lateinit var chatRoomRepository: ChatRoomRepository

    @Autowired
    private lateinit var companionMemberRepository: CompanionMemberRepository

    @Autowired
    private lateinit var idempotencyKeyRepository: IdempotencyKeyRepository

    @Value("\${local.server.port}")
    private var port: Int = 0

    private var userSeq = 0

    private fun url(path: String) = "http://localhost:$port/api/v1$path"

    private fun saveUser(hasProfileImage: Boolean = false): User {
        userSeq++
        val user = User(
            email = null,
            nickname = "pa$userSeq",
            authProvider = AuthProvider.KAKAO,
            externalId = "pa-ext-$userSeq",
        )
        user.hasProfileImage = hasProfileImage
        return userRepository.save(user)
    }

    private fun tokenOf(user: User) = jwtProvider.generateAccessToken(user.uuid, Role.USER)

    private fun jsonHeaders(user: User) = HttpHeaders().apply {
        contentType = MediaType.APPLICATION_JSON
        setBearerAuth(tokenOf(user))
    }

    // Party first, then its post: the writer is the party's host at creation.
    private fun createPost(author: User): PostRef {
        val partyRequest = CreatePartyRequest(
            name = "party",
            capacity = CAPACITY,
            itinStart = Instant.now().plusSeconds(ITIN_START_OFFSET_SECONDS),
            itinFinish = Instant.now().plusSeconds(ITIN_FINISH_OFFSET_SECONDS),
            location = "Seoul",
        )
        val party = restTemplate.postForEntity(
            url("/parties"), HttpEntity(partyRequest, jsonHeaders(author)), String::class.java,
        )
        party.statusCode.value() shouldBe HttpStatus.CREATED.value()
        val partyUuid = objectMapper.readValue(party.body, CreatePartyResponse::class.java).uuid

        val request = CreatePostRequest(
            partyUuid = partyUuid, title = "title", content = "content", isInstant = false,
            companionSpec = null, isPlanPublic = null,
        )
        val response = restTemplate.postForEntity(
            url("/posts"), HttpEntity(request, jsonHeaders(author)), String::class.java,
        )
        response.statusCode.value() shouldBe HttpStatus.OK.value()
        return PostRef(objectMapper.readValue(response.body, CreatePostResponse::class.java).uuid, partyUuid)
    }

    private data class PostRef(val post: UUID, val party: UUID) {
        override fun toString() = post.toString()
    }

    // Stands in for a host change (host-auto-delegation): the writer stays a JOINED member, [to] becomes the host.
    private fun moveHost(party: UUID, from: User, to: User) {
        val partyEntity = partyRepository.findByUuid(party) ?: error("party missing")
        companionMemberRepository.findByParty_UuidAndUser_Uuid(party, from.uuid)?.let { companionMemberRepository.delete(it) }
        companionMemberRepository.save(CompanionMember(partyEntity, from, CompanionRole.MEMBER))
        companionMemberRepository.save(CompanionMember(partyEntity, to, CompanionRole.HOST))
    }

    // The state the leave path leaves behind for a COMPLETED party: the host row keeps HOST and turns LEFT.
    private fun completeAndLeaveAsHost(party: UUID, host: User) {
        val partyEntity = partyRepository.findByUuid(party) ?: error("party missing")
        partyEntity.complete()
        partyRepository.save(partyEntity)
        val membership = companionMemberRepository.findByParty_UuidAndUser_Uuid(party, host.uuid)
            ?: error("membership missing")
        membership.leave()
        companionMemberRepository.save(membership)
    }

    private fun updatePost(post: UUID, user: User): Int {
        val body = UpdatePostRequest(title = "edited", content = "content", isInstant = false, companionSpec = null)
        return restTemplate.exchange(
            url("/posts/$post"), HttpMethod.PUT, HttpEntity(body, jsonHeaders(user)), String::class.java,
        ).statusCode.value()
    }

    private fun getJson(path: String, viewer: User): JsonNode {
        val headers = HttpHeaders().apply { setBearerAuth(tokenOf(viewer)) }
        val response = restTemplate.exchange(url(path), HttpMethod.GET, HttpEntity<Void>(headers), String::class.java)
        response.statusCode.value() shouldBe HttpStatus.OK.value()
        return objectMapper.readTree(response.body)
    }

    private fun authorsByPost(page: JsonNode): Map<String, JsonNode> =
        page.get("content").associate { it.get("uuid").asText() to it.get("author") }

    private fun withdraw(user: User) {
        user.withdraw(Instant.now())
        userRepository.save(user)
    }

    private fun purge(user: User) {
        user.withdraw(Instant.now())
        user.anonymize()
        userRepository.save(user)
    }

    init {
        extensions(SpringExtension())

        afterEach {
            idempotencyKeyRepository.deleteAll()
            postRepository.deleteAll()
            companionMemberRepository.deleteAll()
            chatRoomRepository.deleteAll()
            partyRepository.deleteAll()
            userRepository.deleteAll()
        }

        given("게시글 목록을 조회할 때") {
            `when`("정상, 탈퇴 유예 중, 완전 탈퇴 작성자의 글이 섞여 있으면") {
                then("유예 중과 완전 탈퇴 작성자를 가려서 탈퇴로 표시한다") {
                    val viewer = saveUser()
                    val active = saveUser(hasProfileImage = true)
                    val graced = saveUser(hasProfileImage = true)
                    val purged = saveUser(hasProfileImage = true)
                    val activePost = createPost(active)
                    val gracedPost = createPost(graced)
                    val purgedPost = createPost(purged)
                    withdraw(graced)
                    purge(purged)

                    val authors = authorsByPost(getJson("/posts", viewer))

                    authors.getValue(activePost.toString()).let {
                        it.get("uuid").asText() shouldBe active.uuid.toString()
                        it.get("nickname").asText() shouldBe active.nickname
                        it.get("hasProfileImage").asBoolean() shouldBe true
                        it.get("isWithdrawn").asBoolean() shouldBe false
                    }
                    authors.getValue(gracedPost.toString()).let {
                        it.get("uuid").asText() shouldBe graced.uuid.toString()
                        it.get("nickname").asText() shouldBe UserDisplay.WITHDRAWN_NICKNAME
                        it.get("hasProfileImage").asBoolean() shouldBe false
                        it.get("isWithdrawn").asBoolean() shouldBe true
                    }
                    authors.getValue(purgedPost.toString()).let {
                        it.get("uuid").asText() shouldBe purged.uuid.toString()
                        it.get("nickname").asText() shouldBe UserDisplay.WITHDRAWN_NICKNAME
                        it.get("hasProfileImage").asBoolean() shouldBe false
                        it.get("isWithdrawn").asBoolean() shouldBe true
                    }
                }
            }
        }

        given("작성자별 게시글 목록과 게시글 상세를 조회할 때") {
            `when`("작성자가 완전 탈퇴했으면") {
                then("두 응답 모두 작성자를 가려서 탈퇴로 표시한다") {
                    val viewer = saveUser()
                    val purged = saveUser(hasProfileImage = true)
                    val postUuid = createPost(purged)
                    purge(purged)

                    val byAuthor = getJson("/posts/author/${purged.uuid}", viewer)
                        .get("content").single().get("author")
                    val detail = getJson("/posts/${postUuid.post}", viewer).get("author")

                    for (author in listOf(byAuthor, detail)) {
                        author.get("nickname").asText() shouldBe UserDisplay.WITHDRAWN_NICKNAME
                        author.get("hasProfileImage").asBoolean() shouldBe false
                        author.get("isWithdrawn").asBoolean() shouldBe true
                    }
                }
            }

            `when`("작성자가 탈퇴 유예 중이면") {
                then("두 응답 모두 탈퇴 신청부터 작성자를 가려서 탈퇴로 표시한다") {
                    val viewer = saveUser()
                    val graced = saveUser(hasProfileImage = true)
                    val postUuid = createPost(graced)
                    withdraw(graced)

                    val byAuthor = getJson("/posts/author/${graced.uuid}", viewer)
                        .get("content").single().get("author")
                    val detail = getJson("/posts/${postUuid.post}", viewer).get("author")

                    for (author in listOf(byAuthor, detail)) {
                        author.get("nickname").asText() shouldBe UserDisplay.WITHDRAWN_NICKNAME
                        author.get("hasProfileImage").asBoolean() shouldBe false
                        author.get("isWithdrawn").asBoolean() shouldBe true
                    }
                }
            }
        }

        given("AT-004-1 AT-005-1 AT-005-2 모집글을 쓴 사람(A)과 현재 파티장(B)이 다를 때") {
            `when`("상세, 목록, 사용자별 목록을 조회하고 각자 수정을 시도하면") {
                then("대표자와 사용자별 목록은 B 기준이고, 수정은 B만 성공한다") {
                    val viewer = saveUser()
                    val writer = saveUser()
                    val host = saveUser()
                    val ref = createPost(writer)
                    moveHost(ref.party, writer, host)

                    getJson("/posts/${ref.post}", viewer).get("authorUuid").asText() shouldBe host.uuid.toString()
                    authorsByPost(getJson("/posts", viewer)).getValue(ref.post.toString())
                        .get("uuid").asText() shouldBe host.uuid.toString()
                    val hostPosts = getJson("/posts/author/${host.uuid}", viewer).get("content")
                    hostPosts.map { it.get("uuid").asText() } shouldBe listOf(ref.post.toString())
                    getJson("/posts/author/${writer.uuid}", viewer).get("content").size() shouldBe 0

                    updatePost(ref.post, writer) shouldBe HttpStatus.FORBIDDEN.value()
                    updatePost(ref.post, host) shouldBe HttpStatus.OK.value()
                }
            }
        }

        given("AT-001 AT-002 완료된 파티의 파티장(작성자)이 나가 현재 파티장이 없을 때") {
            `when`("목록, 상세, 작성자별 목록을 조회하면") {
                then("대표자는 null이고 작성자를 대신 보여주지 않으며, 작성자별 목록에도 없다") {
                    val viewer = saveUser()
                    val writer = saveUser(hasProfileImage = true)
                    val otherHost = saveUser()
                    val hostless = createPost(writer)
                    val hosted = createPost(otherHost)
                    completeAndLeaveAsHost(hostless.party, writer)

                    val listItems = getJson("/posts", viewer).get("content")
                        .associateBy { it.get("uuid").asText() }
                    val detail = getJson("/posts/${hostless.post}", viewer)
                    for (post in listOf(listItems.getValue(hostless.post.toString()), detail)) {
                        post.get("authorUuid").isNull shouldBe true
                        post.get("author").isNull shouldBe true
                        post.toString().contains(writer.uuid.toString()) shouldBe false
                    }
                    listItems.getValue(hosted.post.toString())
                        .get("authorUuid").asText() shouldBe otherHost.uuid.toString()
                    getJson("/posts/author/${writer.uuid}", viewer).get("content").size() shouldBe 0
                }
            }
        }
    }

    companion object {
        private const val ITIN_START_OFFSET_SECONDS = 3_600L
        private const val ITIN_FINISH_OFFSET_SECONDS = 7_200L
        private const val CAPACITY = 4
    }
}
